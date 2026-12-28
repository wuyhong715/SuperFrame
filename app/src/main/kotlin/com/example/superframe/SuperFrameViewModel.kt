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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SuperFrameViewModel(application: Application) : AndroidViewModel(application) {
    val captureState = FrameHub.state
    private val modelStore = ModelPackStore(application)
    private val _modelStatus = MutableStateFlow(modelStore.status())
    val modelStatus: StateFlow<String> = _modelStatus
    val p0Models: List<P0ModelSpec> = P0ModelCatalog.all
    private val _selectedModel = MutableStateFlow(
        modelStore.activeModel()?.spec ?: P0ModelCatalog.default,
    )
    val selectedModel: StateFlow<P0ModelSpec> = _selectedModel

    fun startProjection(resultCode: Int, resultData: Intent) {
        val context = getApplication<Application>()
        ContextCompat.startForegroundService(
            context,
            ProjectionService.intent(context, resultCode, resultData),
        )
    }

    fun stopProjection() {
        getApplication<Application>().stopService(
            Intent(getApplication(), ProjectionService::class.java),
        )
        FrameHub.stopped("已停止捕获")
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
}
