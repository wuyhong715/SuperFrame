package com.example.superframe

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.superframe.ui.main.MainScreen
import com.example.superframe.ui.theme.SuperFrameTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SuperFrameTheme(darkTheme = false, dynamicColor = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    SuperFrameApp()
                }
            }
        }
    }
}

@Composable
private fun SuperFrameApp(viewModel: SuperFrameViewModel = viewModel()) {
    val captureState = viewModel.captureState.collectAsStateWithLifecycle().value
    val modelStatus = viewModel.modelStatus.collectAsStateWithLifecycle().value
    val selectedModel = viewModel.selectedModel.collectAsStateWithLifecycle().value
    val modelDownloadState = viewModel.modelDownloadState.collectAsStateWithLifecycle().value
    val vfiStatus = viewModel.vfiStatus.collectAsStateWithLifecycle().value
    val selectedVfiModel = viewModel.selectedVfiModel.collectAsStateWithLifecycle().value
    val performanceLogStatus = viewModel.performanceLogStatus.collectAsStateWithLifecycle().value
    val enhancementSettings = viewModel.enhancementSettings.collectAsStateWithLifecycle().value
    val projectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            viewModel.startProjection(result.resultCode, data)
        } else {
            com.example.superframe.capture.FrameHub.stopped("用户取消了屏幕捕获授权")
        }
    }
    val modelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(viewModel::installModel) }
    val vfiModelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(viewModel::installVfiModel) }
    val performanceLogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri -> uri?.let(viewModel::exportPerformanceLog) }

    MainScreen(
        state = captureState,
        modelStatus = modelStatus,
        p0Models = viewModel.p0Models,
        selectedModel = selectedModel,
        onSelectModel = viewModel::selectModel,
        modelDownloadState = modelDownloadState,
        onDownloadModel = viewModel::downloadSelectedModel,
        vfiModels = viewModel.vfiModels,
        selectedVfiModel = selectedVfiModel,
        vfiStatus = vfiStatus,
        onSelectVfiModel = viewModel::selectVfiModel,
        enhancementSettings = enhancementSettings,
        onSuperResolutionEnabled = viewModel::setSuperResolutionEnabled,
        onFrameInterpolationEnabled = viewModel::setFrameInterpolationEnabled,
        onSuperResolutionRegion = viewModel::setSuperResolutionRegion,
        onFrameInterpolationRegion = viewModel::setFrameInterpolationRegion,
        onSuperResolutionProfile = viewModel::setSuperResolutionProfile,
        onSuperResolutionIntensity = viewModel::setSuperResolutionIntensity,
        onFrameInterpolationIntensity = viewModel::setFrameInterpolationIntensity,
        onVfiTarget = viewModel::setVfiTarget,
        onStart = {
            val manager = it.getSystemService(android.media.projection.MediaProjectionManager::class.java)
            projectionLauncher.launch(manager.createScreenCaptureIntent())
        },
        onStop = viewModel::stopProjection,
        onImportModel = { modelLauncher.launch(arrayOf("application/octet-stream", "application/tflite", "*/*")) },
        onImportVfiModel = { vfiModelLauncher.launch(arrayOf("application/octet-stream", "application/tflite", "*/*")) },
        performanceLogStatus = performanceLogStatus,
        onExportPerformanceLog = { performanceLogLauncher.launch("superframe-performance.csv") },
    )
}
