package com.example.superframe.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.pm.ServiceInfo
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.superframe.R
import com.example.superframe.processing.BackendSelector
import com.example.superframe.processing.BackendState
import com.example.superframe.processing.EnhancementRegion
import com.example.superframe.processing.EnhancementSettings
import com.example.superframe.processing.SuperResolutionProfile
import com.example.superframe.processing.VfiTarget
import com.example.superframe.processing.FramePipeline
import com.example.superframe.processing.ModelPackStore
import com.example.superframe.processing.PerformanceSessionMetadata
import com.example.superframe.processing.PerformanceLogStore
import com.example.superframe.processing.VfiBackendSelector
import com.example.superframe.processing.VfiModelPackStore

class ProjectionService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var workerThread: HandlerThread? = null
    private var worker: Handler? = null
    private var pipeline: FramePipeline? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var captureWidth = 0
    private var captureHeight = 0
    private var captureDensity = 0
    private var currentBackendLabel = "NPU→GPU"
    private var captureFrameCount = 0L
    private var performanceLog: PerformanceLogStore? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) return START_NOT_STICKY
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        if (projection != null) return START_STICKY

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val resultData = intent.parcelableIntent<Intent>(EXTRA_RESULT_DATA)
        if (resultCode != Activity.RESULT_OK || resultData == null) {
            FrameHub.stopped("未取得屏幕捕获授权")
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(MediaProjectionManager::class.java)
        projection = manager.getMediaProjection(resultCode, resultData)
        projection?.let { startProjection(it, intent) } ?: run {
            FrameHub.stopped("系统拒绝 MediaProjection")
            stopSelf()
        }
        return START_STICKY
    }

    private fun startProjection(mediaProjection: MediaProjection, requestIntent: Intent) {
        val metrics = displayMetrics()
        val width = metrics.widthPixels.coerceAtMost(MAX_CAPTURE_WIDTH)
        val height = metrics.heightPixels.coerceAtMost(MAX_CAPTURE_HEIGHT)
        val density = metrics.densityDpi
        captureWidth = width
        captureHeight = height
        captureDensity = density
        captureFrameCount = 0L

        workerThread = HandlerThread("superframe-capture").also { it.start() }
        worker = Handler(workerThread!!.looper)
        currentBackendLabel = "NPU→GPU"

        // Model compilation, warm-up, inference and close all stay on this one handler thread.
        // The first frames can arrive while compilation is in progress and are intentionally
        // dropped until the pipeline is ready.
        val callbackHandler = checkNotNull(worker)
        val enhancementSettings = EnhancementSettings(
            superResolutionEnabled = requestIntent.getBooleanExtra(EXTRA_SR_ENABLED, true),
            frameInterpolationEnabled = requestIntent.getBooleanExtra(EXTRA_VFI_ENABLED, true),
            superResolutionRegion = requestIntent.readEnum(EXTRA_SR_REGION, EnhancementRegion.FULL_FRAME),
            frameInterpolationRegion = requestIntent.readEnum(EXTRA_VFI_REGION, EnhancementRegion.FULL_FRAME),
            superResolutionProfile = requestIntent.readEnum(EXTRA_SR_PROFILE, SuperResolutionProfile.BALANCED),
            superResolutionIntensity = requestIntent.getIntExtra(EXTRA_SR_INTENSITY, 85),
            frameInterpolationIntensity = requestIntent.getIntExtra(EXTRA_VFI_INTENSITY, 100),
            vfiTarget = requestIntent.readEnum(EXTRA_VFI_TARGET, VfiTarget.FPS_60),
        )
        imageReader = createImageReader(width, height, callbackHandler)
        callbackHandler.post {
            val installedModel = ModelPackStore(this).activeModel()
            val selection = BackendSelector(this).select(installedModel)
            val installedVfiModel = VfiModelPackStore(this).activeModel()
            val vfiSelection = VfiBackendSelector(this).select(installedVfiModel)
            pipeline = FramePipeline(
                backend = selection.backend,
                config = enhancementSettings.toConfig(width, height),
                interpolationBackend = vfiSelection.backend,
            )
            currentBackendLabel = when {
                installedModel == null -> "NPU→GPU"
                selection.backend.availability.state == BackendState.MODEL_MISSING -> "NPU→GPU"
                else -> "${selection.backend.kind.label} · ${installedModel.spec.displayName.substringBefore(" · ")}"
            }
            if (vfiSelection.backend != null) {
                currentBackendLabel += " + VFI ${vfiSelection.backend.kind.label}"
            }
            performanceLog = PerformanceLogStore(this)
            performanceLog?.startSession(
                PerformanceSessionMetadata(
                    captureWidth = width,
                    captureHeight = height,
                    srModel = installedModel?.spec?.displayName ?: "未安装",
                    srBackend = selection.backend.kind.label,
                    vfiModel = installedVfiModel?.spec?.displayName ?: "未安装",
                    vfiBackend = vfiSelection.backend?.kind?.label ?: "未启用",
                    usesVulkan = vfiSelection.backend?.availability?.detail?.contains("Vulkan") == true,
                ),
            )
            FrameHub.started("$currentBackendLabel · ${selection.backend.availability.detail}")
        }

        projectionCallback = object : MediaProjection.Callback() {
            override fun onCapturedContentResize(width: Int, height: Int) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && width > 0 && height > 0) {
                    // Android 14 can change the selected app window while projection is active.
                    // Recreate ImageReader together with the VirtualDisplay surface so rotation
                    // and window changes do not leave the pipeline reading the old dimensions.
                    worker?.post {
                        if (width == captureWidth && height == captureHeight) return@post
                        val callbackHandler = worker ?: return@post
                        runCatching {
                            val replacement = createImageReader(width, height, callbackHandler)
                            virtualDisplay?.resize(width, height, captureDensity)
                            virtualDisplay?.surface = replacement.surface
                            val previous = imageReader
                            imageReader = replacement
                            captureWidth = width
                            captureHeight = height
                            previous?.close()
                            performanceLog?.recordEvent("resize:${width}x${height}")
                            FrameHub.started("捕获窗口 ${width}×${height}")
                        }.onFailure { error ->
                            FrameHub.started("捕获窗口调整失败 · ${error.message ?: "保持原尺寸"}")
                        }
                    }
                }
            }

            override fun onCapturedContentVisibilityChanged(isVisible: Boolean) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !isVisible) {
                    FrameHub.started("捕获窗口暂时不可见")
                }
            }

            override fun onStop() {
                FrameHub.stopped("系统已停止屏幕捕获")
                stopCapture()
                stopSelf()
            }
        }
        mediaProjection.registerCallback(projectionCallback!!, worker)
        virtualDisplay = mediaProjection.createVirtualDisplay(
            "SuperFrameCapture",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface,
            null,
            callbackHandler,
        )
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun stopCapture() {
        projectionCallback?.let { callback -> projection?.unregisterCallback(callback) }
        projectionCallback = null
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        performanceLog?.stopSession()
        performanceLog = null
        val pipelineToClose = pipeline
        pipeline = null
        worker?.post { pipelineToClose?.close() }
        projection?.stop()
        projection = null
        workerThread?.quitSafely()
        workerThread = null
        worker = null
        captureWidth = 0
        captureHeight = 0
        captureDensity = 0
        captureFrameCount = 0L
    }

    private fun buildNotification(): Notification {
        val channelId = "superframe_projection"
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    getString(R.string.projection_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(getString(R.string.projection_notification))
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun displayMetrics(): DisplayMetrics {
        val manager = getSystemService(WindowManager::class.java)
        return DisplayMetrics().also { metrics ->
            @Suppress("DEPRECATION")
            manager.defaultDisplay.getRealMetrics(metrics)
        }
    }

    private fun createImageReader(width: Int, height: Int, handler: Handler): ImageReader =
        ImageReader.newInstance(width, height, android.graphics.PixelFormat.RGBA_8888, 2).also { reader ->
            reader.setOnImageAvailableListener({ availableReader ->
                availableReader.acquireLatestImage()?.use { image ->
                    captureFrameCount += 1
                    val bitmap = image.toBitmap()
                    val processedFrames = pipeline?.processWithInterpolation(bitmap) ?: return@use
                    processedFrames.forEach { processed ->
                        performanceLog?.recordFrame(
                            captureFrame = captureFrameCount,
                            outputFrame = processed.frameIndex,
                            backend = currentBackendLabel,
                            inferenceMs = processed.inferenceMs,
                            averageInferenceMs = processed.averageInferenceMs,
                        )
                        FrameHub.update(
                            frame = processed.bitmap,
                            backendLabel = currentBackendLabel,
                            inferenceMs = processed.inferenceMs,
                            frameIndex = processed.frameIndex,
                        )
                    }
                }
            }, handler)
        }

    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_SR_ENABLED = "sr_enabled"
        const val EXTRA_VFI_ENABLED = "vfi_enabled"
        const val EXTRA_SR_REGION = "sr_region"
        const val EXTRA_VFI_REGION = "vfi_region"
        const val EXTRA_SR_PROFILE = "sr_profile"
        const val EXTRA_SR_INTENSITY = "sr_intensity"
        const val EXTRA_VFI_INTENSITY = "vfi_intensity"
        const val EXTRA_VFI_TARGET = "vfi_target"
        private const val NOTIFICATION_ID = 9001
        private const val MAX_CAPTURE_WIDTH = 1920
        private const val MAX_CAPTURE_HEIGHT = 1080

        fun intent(
            context: Context,
            resultCode: Int,
            resultData: Intent,
            settings: EnhancementSettings = EnhancementSettings(),
        ): Intent =
            Intent(context, ProjectionService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
                putExtra(EXTRA_SR_ENABLED, settings.superResolutionEnabled)
                putExtra(EXTRA_VFI_ENABLED, settings.frameInterpolationEnabled)
                putExtra(EXTRA_SR_REGION, settings.superResolutionRegion.name)
                putExtra(EXTRA_VFI_REGION, settings.frameInterpolationRegion.name)
                putExtra(EXTRA_SR_PROFILE, settings.superResolutionProfile.name)
                putExtra(EXTRA_SR_INTENSITY, settings.superResolutionIntensity)
                putExtra(EXTRA_VFI_INTENSITY, settings.frameInterpolationIntensity)
                putExtra(EXTRA_VFI_TARGET, settings.vfiTarget.name)
            }
    }

}

private inline fun <reified T : Enum<T>> Intent.readEnum(key: String, default: T): T =
    runCatching { enumValueOf<T>(getStringExtra(key).orEmpty()) }.getOrDefault(default)

private fun Image.toBitmap(): Bitmap {
    val plane = planes.first()
    val pixelStride = plane.pixelStride
    val rowStride = plane.rowStride
    val rowPadding = rowStride - pixelStride * width
    val padded = Bitmap.createBitmap(
        width + rowPadding / pixelStride,
        height,
        Bitmap.Config.ARGB_8888,
    )
    padded.copyPixelsFromBuffer(plane.buffer)
    val cropped = Bitmap.createBitmap(padded, 0, 0, width, height)
    if (cropped !== padded) padded.recycle()
    return cropped
}

@Suppress("DEPRECATION")
private inline fun <reified T : android.os.Parcelable> Intent.parcelableIntent(key: String): T? =
    if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(key, T::class.java)
    else getParcelableExtra(key)
