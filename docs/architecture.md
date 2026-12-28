# SuperFrame 首版架构

## 运行时链路

`MainActivity` 请求 `MediaProjectionManager.createScreenCaptureIntent()`。授权结果交给 `ProjectionService`，服务声明 `mediaProjection` 前台服务类型并创建 `VirtualDisplay`。`ImageReader` 在单独的 `HandlerThread` 上接收 RGBA 帧，转换为 `Bitmap` 后交给 `FramePipeline`。处理结果通过进程内 `FrameHub` 暴露给 Compose 预览。

当启用 VFI 时，管线保存上一内容帧并在检测到有效变化时输出 `midpoint → current`。Vulkan compute 负责固定到 `448×256` 的双帧缩放和 RGBA→RGB 打包，LiteRT 负责 VFI 推理，然后每个输出再进入独立的 P0 SR 阶段。VFI 运行失败会关闭该会话并降级为单帧 SR。

## 后端选择

`BackendSelector.preferredBackends` 固定为 `NPU → GPU`。有模型文件时，LiteRT `CompiledModel` 会在后台线程尝试对应加速器并复用输入输出缓冲区。模型文件缺失或图编译失败时，UI 显示具体状态并保留原始帧预览，避免黑屏或崩溃。

首版接入 Qualcomm LiteRT NPU runtime。其他厂商通过增加对应的 LiteRT vendor runtime 扩展，不改动捕获和 UI 层。

## 模型包

模型包通过系统文件选择器按 P0 型号导入到应用私有目录。`ModelPackStore.installFromUri` 先写临时文件，再原子替换正式文件，可选 SHA-256 校验。文件位于 `filesDir/models/p0/`，当前支持 QuickSRNetLarge、QuickSRNetMedium、QuickSRNetSmall 和 XLSR 的 w8a8 TFLite 资产。`SrBitmapPreprocessor` 将捕获帧 letterbox 到 RGB uint8 `[1,128,128,3]`，并将 RGB uint8 `[1,512,512,3]` 输出裁剪后缩放回预览尺寸。

VFI 部署包位于 `filesDir/models/vfi/`。三个固定文件名分别对应 RIFE v4.6、RIFE v4.22-lite 和 IFRNet-S。输入是两帧拼接的 RGB uint8 `[1,256,448,6]`。RIFE 输出 midpoint frame，IFRNet-S ANVIL 变体输出 INT8 residual，由 Kotlin 侧与两帧均值合成。模型必须是带 `TFL3` 标识的 LiteRT FlatBuffer，原始 `.pkl` 和 checkpoint 会在导入时拒绝。

P0 下载器从固定的 Qualcomm AI Hub HTTPS zip 地址下载并校验 SHA-256，只提取预期的模型条目。每次捕获会话在 `filesDir/performance/` 生成 CSV，记录后端、模型、窗口尺寸、帧号、推理耗时、内存 PSS 和系统热状态。用户可以在主界面将最近日志复制到系统文件选择器指定的位置。

## 生命周期和安全

- 用户每次主动触发捕获授权
- 捕获期间显示系统前台通知
- 用户撤销授权时停止虚拟显示、ImageReader、LiteRT 会话和后台线程
- 所有帧只在应用进程内处理，不上传网络
- `FLAG_SECURE`、DRM 和黑屏内容通过预览结果和状态提示暴露给用户

## 后续实现顺序

1. 在 Qualcomm 旗舰机导入已验证的 P0 SR 模型，测量 NPU 与 GPU 的端到端延迟
2. 在 Qualcomm 旗舰机完成 VFI 部署包的 NPU/GPU profiling 和量化误差验证。AI Hub 0.70.0 的超分目录不包含可直接复用的 VFI 模型
3. 优化独立的帧时钟和 30→60 插帧队列，加入丢帧与温控降级策略
4. 使用 MediaCodec 编码短片并复用同一处理帧
5. 接入 AudioPlaybackCapture 的可用性检查和音画同步校正
