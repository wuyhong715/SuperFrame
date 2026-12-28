package com.example.superframe.capture

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-local bridge between the projection foreground service and the Compose preview. */
object FrameHub {
    private val _state = MutableStateFlow(CaptureState())
    val state: StateFlow<CaptureState> = _state.asStateFlow()

    fun update(frame: Bitmap, backendLabel: String, inferenceMs: Long, frameIndex: Long) {
        _state.value = CaptureState(
            running = true,
            frame = frame,
            backendLabel = backendLabel,
            inferenceMs = inferenceMs,
            frameIndex = frameIndex,
            message = null,
        )
    }

    fun started(message: String? = null) {
        _state.value = _state.value.copy(running = true, message = message)
    }

    fun stopped(message: String? = null) {
        _state.value = CaptureState(running = false, message = message)
    }
}

data class CaptureState(
    val running: Boolean = false,
    val frame: Bitmap? = null,
    val backendLabel: String = "未启动",
    val inferenceMs: Long = 0L,
    val frameIndex: Long = 0L,
    val message: String? = null,
)
