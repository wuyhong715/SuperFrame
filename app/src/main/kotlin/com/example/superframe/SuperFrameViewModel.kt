package com.example.superframe

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.superframe.capture.FrameHub
import com.example.superframe.capture.ProjectionService
import com.example.superframe.processing.ModelPackStore
import com.example.superframe.processing.P0ModelCatalog
import com.example.superframe.processing.P0ModelId
import com.example.superframe.processing.P0ModelSpec
import com.example.superframe.processing.PerformanceLogStore
import com.example.superframe.processing.VfiModelCatalog
import com.example.superframe.processing.VfiModelId
import com.example.superframe.processing.VfiModelPackStore
import com.example.superframe.processing.VfiModelSpec
import com.example.superframe.processing.EnhancementSettings
import com.example.superframe.processing.EnhancementSettingsStore
import com.example.superframe.processing.EnhancementRegion
import com.example.superframe.processing.SuperResolutionProfile
import com.example.superframe.processing.VfiTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SuperFrameViewModel(application: Application) : AndroidViewModel(application) {
    val captureState = FrameHub.state
    private val modelStore = ModelPackStore(application)
    private val vfiModelStore = VfiModelPackStore(application)
    private val enhancementSettingsStore = EnhancementSettingsStore(application)
    private val _modelStatus = MutableStateFlow(modelStore.status())
    val modelStatus: StateFlow<String> = _modelStatus
    private val _modelDownloadState = MutableStateFlow(ModelDownloadState())
    val modelDownloadState: StateFlow<ModelDownloadState> = _modelDownloadState
    val p0Models: List<P0ModelSpec> = P0ModelCatalog.all
    private val _selectedModel = MutableStateFlow(
        modelStore.activeModel()?.spec ?: P0ModelCatalog.default,
    )
    val selectedModel: StateFlow<P0ModelSpec> = _selectedModel
    private val _vfiStatus = MutableStateFlow(vfiModelStore.status())
    val vfiStatus: StateFlow<String> = _vfiStatus
    val vfiModels: List<VfiModelSpec> = VfiModelCatalog.all
    private val _selectedVfiModel = MutableStateFlow(
        vfiModelStore.activeModel()?.spec ?: VfiModelCatalog.default,
    )
    val selectedVfiModel: StateFlow<VfiModelSpec> = _selectedVfiModel
    private val _enhancementSettings = MutableStateFlow(enhancementSettingsStore.load())
    val enhancementSettings: StateFlow<EnhancementSettings> = _enhancementSettings

    fun startProjection(resultCode: Int, resultData: Intent) {
        val context = getApplication<Application>()
        ContextCompat.startForegroundService(
            context,
            ProjectionService.intent(context, resultCode, resultData, _enhancementSettings.value),
        )
    }

    fun setEnhancementSettings(settings: EnhancementSettings) {
        _enhancementSettings.value = settings
        enhancementSettingsStore.save(settings)
    }

    fun setSuperResolutionEnabled(enabled: Boolean) = setEnhancementSettings(
        _enhancementSettings.value.copy(superResolutionEnabled = enabled),
    )

    fun setFrameInterpolationEnabled(enabled: Boolean) = setEnhancementSettings(
        _enhancementSettings.value.copy(frameInterpolationEnabled = enabled),
    )

    fun setSuperResolutionRegion(region: EnhancementRegion) = setEnhancementSettings(
        _enhancementSettings.value.copy(superResolutionRegion = region),
    )

    fun setFrameInterpolationRegion(region: EnhancementRegion) = setEnhancementSettings(
        _enhancementSettings.value.copy(frameInterpolationRegion = region),
    )

    fun setSuperResolutionProfile(profile: SuperResolutionProfile) = setEnhancementSettings(
        _enhancementSettings.value.withProfile(profile),
    )

    fun setSuperResolutionIntensity(intensity: Int) = setEnhancementSettings(
        _enhancementSettings.value.copy(superResolutionIntensity = intensity),
    )

    fun setFrameInterpolationIntensity(intensity: Int) = setEnhancementSettings(
        _enhancementSettings.value.copy(frameInterpolationIntensity = intensity),
    )

    fun setVfiTarget(target: VfiTarget) = setEnhancementSettings(
        _enhancementSettings.value.copy(vfiTarget = target),
    )

    fun stopProjection() {
        getApplication<Application>().stopService(
            Intent(getApplication(), ProjectionService::class.java),
        )
        FrameHub.stopped("已停止捕获")
        refreshPerformanceLogStatus()
    }

    fun selectModel(modelId: P0ModelId) {
        val spec = P0ModelCatalog.get(modelId)
        if (modelStore.selectModel(spec)) {
            _selectedModel.value = spec
            _modelStatus.value = modelStore.status()
        } else {
            _selectedModel.value = spec
            _modelStatus.value = "${spec.displayName} · 待导入"
        }
    }

    fun installModel(uri: Uri) {
        val spec = _selectedModel.value
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { modelStore.installFromUri(uri, spec) }
            }
            _modelStatus.value = result.fold(
                onSuccess = {
                    _selectedModel.value = spec
                    modelStore.status()
                },
                onFailure = { "安装失败 · ${it.message ?: "无法读取模型"}" },
            )
        }
    }

    fun downloadSelectedModel() {
        if (_modelDownloadState.value.downloading) return
        val spec = _selectedModel.value
        _modelDownloadState.value = ModelDownloadState(
            downloading = true,
            modelName = spec.displayName,
            message = "准备下载",
        )
        viewModelScope.launch {
            var lastReportedPercent = -1
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    modelStore.download(spec) { downloaded, total ->
                        val percent = if (total > 0L) (downloaded * 100 / total).toInt() else -1
                        if (percent != lastReportedPercent) {
                            lastReportedPercent = percent
                            _modelDownloadState.value = ModelDownloadState(
                                downloading = true,
                                modelName = spec.displayName,
                                downloadedBytes = downloaded,
                                totalBytes = total,
                                message = if (percent >= 0) "下载中 $percent%" else "下载中",
                            )
                        }
                    }
                }
            }
            _modelDownloadState.value = result.fold(
                onSuccess = {
                    _selectedModel.value = spec
                    _modelStatus.value = modelStore.status()
                    ModelDownloadState(modelName = spec.displayName, message = "下载完成")
                },
                onFailure = {
                    ModelDownloadState(modelName = spec.displayName, message = "下载失败 · ${it.message ?: "网络或校验错误"}")
                },
            )
        }
    }

    fun selectVfiModel(modelId: VfiModelId) {
        val spec = VfiModelCatalog.get(modelId)
        if (vfiModelStore.selectModel(spec)) {
            _selectedVfiModel.value = spec
            _vfiStatus.value = vfiModelStore.status()
        } else {
            _selectedVfiModel.value = spec
            _vfiStatus.value = "${spec.displayName} · 待导入部署包"
        }
    }

    fun installVfiModel(uri: Uri) {
        val spec = _selectedVfiModel.value
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { vfiModelStore.installFromUri(uri, spec) }
            }
            _vfiStatus.value = result.fold(
                onSuccess = {
                    _selectedVfiModel.value = spec
                    vfiModelStore.status()
                },
                onFailure = { "VFI 安装失败 · ${it.message ?: "无法读取部署包"}" },
            )
        }
    }

    fun exportPerformanceLog(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { PerformanceLogStore(getApplication()).copyLatestTo(uri) }
            }
            _performanceLogStatus.value = result.fold(
                onSuccess = { "已导出性能日志 · ${it / 1024} KB" },
                onFailure = { "导出失败 · ${it.message ?: "没有可用日志"}" },
            )
        }
    }

    fun refreshPerformanceLogStatus() {
        _performanceLogStatus.value = PerformanceLogStore(getApplication()).status()
    }

    private val _performanceLogStatus = MutableStateFlow(PerformanceLogStore(application).status())
    val performanceLogStatus: StateFlow<String> = _performanceLogStatus
}

data class ModelDownloadState(
    val downloading: Boolean = false,
    val modelName: String = "",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val message: String = "",
) {
    val progress: Float?
        get() = totalBytes.takeIf { it > 0L }?.let { downloadedBytes.toFloat() / it }
}
