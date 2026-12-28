package com.example.superframe.processing

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import java.io.File
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

data class PerformanceSessionMetadata(
    val captureWidth: Int,
    val captureHeight: Int,
    val srModel: String,
    val srBackend: String,
    val vfiModel: String,
    val vfiBackend: String,
    val usesVulkan: Boolean,
)

/** Buffered CSV logger for frame timing and device conditions during a capture session. */
class PerformanceLogStore(private val context: Context) {
    private val directory = File(context.filesDir, "performance").apply { mkdirs() }
    private var currentFile: File? = null
    private val pending = StringBuilder()
    private var rowCount = 0

    @Synchronized
    fun startSession(metadata: PerformanceSessionMetadata): File {
        flushLocked()
        val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US)
            .format(java.time.ZonedDateTime.now())
        val file = File(directory, "performance-$timestamp.csv")
        currentFile = file
        rowCount = 0
        file.writeText(HEADER + "\n")
        appendLocked(
            listOf(
                Instant.now().toString(),
                "session",
                "",
                "",
                metadata.captureWidth.toString(),
                metadata.captureHeight.toString(),
                metadata.srBackend,
                metadata.srModel,
                metadata.vfiBackend,
                metadata.vfiModel,
                metadata.usesVulkan.toString(),
                "",
                "",
                memoryMb().toString(),
                thermalStatus().toString(),
                "start",
            ),
        )
        flushLocked()
        return file
    }

    @Synchronized
    fun recordFrame(
        captureFrame: Long,
        outputFrame: Long,
        backend: String,
        inferenceMs: Long,
        averageInferenceMs: Long,
    ) {
        if (currentFile == null) return
        appendLocked(
            listOf(
                Instant.now().toString(),
                "frame",
                captureFrame.toString(),
                outputFrame.toString(),
                "",
                "",
                backend,
                "",
                "",
                "",
                "",
                inferenceMs.toString(),
                averageInferenceMs.toString(),
                memoryMb().toString(),
                thermalStatus().toString(),
                "",
            ),
        )
        if (rowCount % FLUSH_EVERY_ROWS == 0) flushLocked()
    }

    @Synchronized
    fun recordEvent(event: String) {
        if (currentFile == null) return
        appendLocked(
            listOf(
                Instant.now().toString(),
                "event",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                memoryMb().toString(),
                thermalStatus().toString(),
                event,
            ),
        )
        flushLocked()
    }

    @Synchronized
    fun stopSession() {
        recordEvent("stop")
        flushLocked()
        currentFile = null
    }

    @Synchronized
    fun status(): String {
        flushLocked()
        val file = latestFile() ?: return "暂无性能日志"
        return "${file.name} · ${file.length() / 1024} KB"
    }

    @Synchronized
    fun copyLatestTo(uri: Uri): Long {
        flushLocked()
        val source = latestFile() ?: error("暂无可导出的性能日志")
        val output = context.contentResolver.openOutputStream(uri) ?: error("无法打开导出目标")
        source.inputStream().use { input -> output.use { input.copyTo(it) } }
        return source.length()
    }

    private fun appendLocked(columns: List<String>) {
        pending.append(columns.joinToString(",") { csvEscape(it) }).append('\n')
        rowCount += 1
    }

    private fun flushLocked() {
        val file = currentFile ?: return
        if (pending.isEmpty()) return
        file.appendText(pending.toString())
        pending.clear()
    }

    private fun latestFile(): File? = directory.listFiles { file ->
        file.isFile && file.extension == "csv"
    }?.maxByOrNull { it.lastModified() }

    private fun memoryMb(): Long {
        val info = Debug.MemoryInfo()
        Debug.getMemoryInfo(info)
        return info.totalPss / 1024L
    }

    private fun thermalStatus(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.getSystemService(PowerManager::class.java)?.currentThermalStatus
                ?: PowerManager.THERMAL_STATUS_NONE
        } else {
            -1
        }

    private fun csvEscape(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' }) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }

    companion object {
        private const val FLUSH_EVERY_ROWS = 16
        private const val HEADER =
            "timestamp,event,capture_frame,output_frame,capture_width,capture_height," +
                "backend,sr_model,vfi_backend,vfi_model,uses_vulkan,inference_ms," +
                "average_inference_ms,memory_pss_mb,thermal_status,detail"
    }
}
