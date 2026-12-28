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

    fun installModel(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { modelStore.installFromUri(uri) }
            }
            _modelStatus.value = result.fold(
                onSuccess = { modelStore.status() },
                onFailure = { "安装失败 · ${it.message ?: "无法读取模型"}" },
            )
        }
    }
}
