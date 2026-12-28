package com.example.superframe.ui.main

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.example.superframe.capture.CaptureState
import com.example.superframe.processing.P0ModelId
import com.example.superframe.processing.P0ModelSpec
import com.example.superframe.ModelDownloadState
import com.example.superframe.processing.VfiModelId
import com.example.superframe.processing.VfiModelSpec
import com.example.superframe.processing.VfiSourceCatalog
import com.example.superframe.processing.EnhancementRegion
import com.example.superframe.processing.EnhancementSettings
import com.example.superframe.processing.SuperResolutionProfile
import com.example.superframe.processing.VfiTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    state: CaptureState,
    onStart: (Context) -> Unit,
    onStop: () -> Unit,
    modelStatus: String = "未安装模型包",
    p0Models: List<P0ModelSpec> = emptyList(),
    selectedModel: P0ModelSpec? = null,
    onSelectModel: (P0ModelId) -> Unit = {},
    modelDownloadState: ModelDownloadState = ModelDownloadState(),
    onDownloadModel: () -> Unit = {},
    vfiModels: List<VfiModelSpec> = emptyList(),
    selectedVfiModel: VfiModelSpec? = null,
    vfiStatus: String = "未安装 VFI 部署包",
    onSelectVfiModel: (VfiModelId) -> Unit = {},
    onImportModel: () -> Unit = {},
    onImportVfiModel: () -> Unit = {},
    enhancementSettings: EnhancementSettings = EnhancementSettings(),
    onSuperResolutionEnabled: (Boolean) -> Unit = {},
    onFrameInterpolationEnabled: (Boolean) -> Unit = {},
    onSuperResolutionRegion: (EnhancementRegion) -> Unit = {},
    onFrameInterpolationRegion: (EnhancementRegion) -> Unit = {},
    onSuperResolutionProfile: (SuperResolutionProfile) -> Unit = {},
    onSuperResolutionIntensity: (Int) -> Unit = {},
    onFrameInterpolationIntensity: (Int) -> Unit = {},
    onVfiTarget: (VfiTarget) -> Unit = {},
    performanceLogStatus: String = "暂无性能日志",
    onExportPerformanceLog: () -> Unit = {},
) {
    val context = LocalContext.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("超帧实验室", fontWeight = FontWeight.SemiBold)
                        Text(
                            "MediaProjection · 端侧实时增强",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HeroCard(running = state.running)
            PreviewCard(state)
            ControlCard(
                running = state.running,
                onStart = { onStart(context) },
                onStop = onStop,
            )
            EnhancementScopeCard(
                settings = enhancementSettings,
                onSuperResolutionEnabled = onSuperResolutionEnabled,
                onFrameInterpolationEnabled = onFrameInterpolationEnabled,
                onSuperResolutionRegion = onSuperResolutionRegion,
                onFrameInterpolationRegion = onFrameInterpolationRegion,
                onSuperResolutionProfile = onSuperResolutionProfile,
                onSuperResolutionIntensity = onSuperResolutionIntensity,
                onFrameInterpolationIntensity = onFrameInterpolationIntensity,
                onVfiTarget = onVfiTarget,
            )
            BackendCard(
                state = state,
                modelStatus = modelStatus,
                p0Models = p0Models,
                selectedModel = selectedModel,
                onSelectModel = onSelectModel,
                modelDownloadState = modelDownloadState,
                onDownloadModel = onDownloadModel,
                vfiModels = vfiModels,
                selectedVfiModel = selectedVfiModel,
                vfiStatus = vfiStatus,
                onSelectVfiModel = onSelectVfiModel,
                onImportModel = onImportModel,
                onImportVfiModel = onImportVfiModel,
            )
            PerformanceCard(
                status = performanceLogStatus,
                onExport = onExportPerformanceLog,
            )
            LimitationsCard()
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun HeroCard(running: Boolean) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF4FF)),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFCFE5FF)),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (running) "正在增强屏幕画面" else "准备开始实时增强",
                style = MaterialTheme.typography.headlineSmall,
                color = Color(0xFF12395B),
                fontWeight = FontWeight.Bold,
            )
            Text(
                "捕获画面只会在本机处理。P0 超分模型支持 NPU 优先、GPU 回退，模型包安装后即可实时增强。",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF4D6680),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill("目标 2× 超分")
                StatusPill("目标 30→60 FPS")
                StatusPill("端侧离线")
            }
        }
    }
}

@Composable
private fun StatusPill(label: String) {
    Surface(
        color = Color.White,
        contentColor = Color(0xFF007AFF),
        shape = RoundedCornerShape(50),
        shadowElevation = 1.dp,
    ) {
        Text(label, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun PreviewCard(state: CaptureState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("实时预览", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    if (state.running) "LIVE" else "IDLE",
                    color = if (state.running) Color(0xFF2E9B68) else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF0D1318)),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = state.frame
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "捕获的屏幕画面",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Text(
                        state.message ?: "点击开始捕获，选择整屏或单个 App",
                        color = Color(0xFF91A1AE),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Metric("后端", state.backendLabel)
                Metric("推理", if (state.inferenceMs > 0) "${state.inferenceMs} ms" else "等待模型")
                Metric("帧", state.frameIndex.toString())
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ControlCard(running: Boolean, onStart: () -> Unit, onStop: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("捕获控制", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onStart, enabled = !running, modifier = Modifier.weight(1f)) { Text("开始捕获") }
                OutlinedButton(onClick = onStop, enabled = running, modifier = Modifier.weight(1f)) { Text("停止") }
            }
            Text(
                "系统授权窗口会让你选择整屏或单个 App。增强结果显示在本应用窗口，不会注入或替换原应用画面。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EnhancementScopeCard(
    settings: EnhancementSettings,
    onSuperResolutionEnabled: (Boolean) -> Unit,
    onFrameInterpolationEnabled: (Boolean) -> Unit,
    onSuperResolutionRegion: (EnhancementRegion) -> Unit,
    onFrameInterpolationRegion: (EnhancementRegion) -> Unit,
    onSuperResolutionProfile: (SuperResolutionProfile) -> Unit,
    onSuperResolutionIntensity: (Int) -> Unit,
    onFrameInterpolationIntensity: (Int) -> Unit,
    onVfiTarget: (VfiTarget) -> Unit,
) {
    AppSectionCard(
        title = "增强范围",
        subtitle = "分别控制超分和超帧的覆盖区域、强度与帧率目标",
    ) {
        SettingRow(
            title = "超分",
            detail = "提升细节清晰度",
            checked = settings.superResolutionEnabled,
            onCheckedChange = onSuperResolutionEnabled,
        )
        ScopeChoice(
            label = "处理区域",
            selected = settings.superResolutionRegion,
            choices = EnhancementRegion.entries,
            onSelected = onSuperResolutionRegion,
        )
        ScopeChoice(
            label = "质量档位",
            selected = settings.superResolutionProfile,
            choices = SuperResolutionProfile.entries,
            onSelected = onSuperResolutionProfile,
        )
        IntensitySlider(
            label = "超分强度",
            value = settings.superResolutionIntensity,
            enabled = settings.superResolutionEnabled,
            onValueChange = onSuperResolutionIntensity,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SettingRow(
            title = "超帧",
            detail = "生成中间帧，目标 30 → 60",
            checked = settings.frameInterpolationEnabled,
            onCheckedChange = onFrameInterpolationEnabled,
        )
        ScopeChoice(
            label = "处理区域",
            selected = settings.frameInterpolationRegion,
            choices = EnhancementRegion.entries,
            onSelected = onFrameInterpolationRegion,
        )
        ScopeChoice(
            label = "帧率目标",
            selected = settings.vfiTarget,
            choices = VfiTarget.entries,
            onSelected = onVfiTarget,
        )
        IntensitySlider(
            label = "超帧强度",
            value = settings.frameInterpolationIntensity,
            enabled = settings.frameInterpolationEnabled && settings.vfiTarget.enabled,
            onValueChange = onFrameInterpolationIntensity,
        )
    }
}

@Composable
private fun AppSectionCard(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}

@Composable
private fun <T> ScopeChoice(
    label: String,
    selected: T,
    choices: List<T>,
    onSelected: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            choices.forEach { choice ->
                val choiceLabel = when (choice) {
                    is EnhancementRegion -> choice.label
                    is SuperResolutionProfile -> choice.label
                    is VfiTarget -> choice.label
                    else -> choice.toString()
                }
                FilterChip(
                    selected = choice == selected,
                    onClick = { onSelected(choice) },
                    label = { Text(choiceLabel) },
                )
            }
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun IntensitySlider(
    label: String,
    value: Int,
    enabled: Boolean,
    onValueChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text("$value%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.coerceIn(0, 100).toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = 0f..100f,
            steps = 9,
            enabled = enabled,
        )
    }
}

@Composable
private fun BackendCard(
    state: CaptureState,
    modelStatus: String,
    p0Models: List<P0ModelSpec>,
    selectedModel: P0ModelSpec?,
    onSelectModel: (P0ModelId) -> Unit,
    modelDownloadState: ModelDownloadState,
    onDownloadModel: () -> Unit,
    vfiModels: List<VfiModelSpec>,
    selectedVfiModel: VfiModelSpec?,
    vfiStatus: String,
    onSelectVfiModel: (VfiModelId) -> Unit,
    onImportModel: () -> Unit,
    onImportVfiModel: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("推理策略", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = state.backendLabel.startsWith("NPU"), onClick = {}, label = { Text("NPU 优先") })
                FilterChip(selected = state.backendLabel.startsWith("GPU"), onClick = {}, label = { Text("GPU 回退") })
            }
            if (p0Models.isNotEmpty()) {
                Text("P0 超分模型", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    p0Models.forEach { model ->
                        FilterChip(
                            selected = selectedModel?.id == model.id,
                            onClick = { onSelectModel(model.id) },
                            label = { Text(model.displayName) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            if (vfiModels.isNotEmpty()) {
                HorizontalDivider()
                Text("VFI 模型部署包（固定形状 W8A8 TFLite）", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    vfiModels.forEach { model ->
                        FilterChip(
                            selected = selectedVfiModel?.id == model.id,
                            onClick = { onSelectVfiModel(model.id) },
                            label = { Text(model.displayName) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("VFI 状态", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(vfiStatus, style = MaterialTheme.typography.bodyMedium)
                    }
                    OutlinedButton(onClick = onImportVfiModel) { Text("导入 VFI") }
                }
                selectedVfiModel?.let { model ->
                    val source = VfiSourceCatalog.get(model.id)
                    Text(
                        "可信来源：${source.repositoryUrl} · ${source.license} · ${if (source.conversionRequired) "需先转换" else "可直接部署"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "只能导入转换后的 .tflite 部署包。RIFE .pkl 与 IFRNet 原始 checkpoint 需要先导出为固定 [1,256,448,6]、NHWC、INT8 模型。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("模型包", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(modelStatus, style = MaterialTheme.typography.bodyMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onDownloadModel,
                        enabled = !modelDownloadState.downloading,
                    ) {
                        Text(if (modelDownloadState.downloading) "下载中" else "下载")
                    }
                    OutlinedButton(onClick = onImportModel) { Text("导入") }
                }
            }
            if (modelDownloadState.message.isNotBlank()) {
                modelDownloadState.progress?.let { progress ->
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
                Text(
                    modelDownloadState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider()
            Text(
                "当前选中的 w8a8 TFLite 模型会按 NPU→GPU 顺序尝试。没有安装模型包时，预览仍可用于验证捕获、旋转和显示链路。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PerformanceCard(status: String, onExport: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("性能日志", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "记录后端、模型、推理耗时、内存和热状态",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(status, style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = onExport) { Text("导出 CSV") }
        }
    }
}

@Composable
private fun LimitationsCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("首版提示", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("• DRM 或 FLAG_SECURE 内容可能显示黑屏\n• 捕获和增强会增加延迟、功耗与温升\n• NPU 适配按芯片厂商分批验证\n• 录制导出将在同一条帧管线接入 MediaCodec", style = MaterialTheme.typography.bodySmall)
        }
    }
}
