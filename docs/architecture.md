# SuperFrame 首版架构

## 运行时链路

`MainActivity` 请求 `MediaProjectionManager.createScreenCaptureIntent()`。授权结果交给 `ProjectionService`，服务声明 `mediaProjection` 前台服务类型并创建 `VirtualDisplay`。`ImageReader` 在单独的 `HandlerThread` 上接收 RGBA 帧，转换为 `Bitmap` 后交给 `FramePipeline`。处理结果通过进程内 `FrameHub` 暴露给 Compose 预览。

## 后端选择

`BackendSelector.preferredBackends` 固定为 `NPU → GPU`。有模型文件时，LiteRT `CompiledModel` 会在后台线程尝试对应加速器并复用输入输出缓冲区。模型文件缺失或图编译失败时，UI 显示具体状态并保留原始帧预览，避免黑屏或崩溃。

首版接入 Qualcomm LiteRT NPU runtime。其他厂商通过增加对应的 LiteRT vendor runtime 扩展，不改动捕获和 UI 层。

## 模型包

模型包通过系统文件选择器导入到应用私有目录。`ModelPackStore.installFromUri` 先写临时文件，再原子替换正式文件，可选 SHA-256 校验。当前默认文件名为 `superframe-sr-vfi.tflite`。模型输入尺寸、归一化、输出布局和 SR/VFI 时间戳契约冻结后，再补充 `LiteRtBackend.enhance` 的张量预处理和输出重建。

## 生命周期和安全

- 用户每次主动触发捕获授权
- 捕获期间显示系统前台通知
- 用户撤销授权时停止虚拟显示、ImageReader、LiteRT 会话和后台线程
- 所有帧只在应用进程内处理，不上传网络
- `FLAG_SECURE`、DRM 和黑屏内容通过预览结果和状态提示暴露给用户

## 后续实现顺序

1. 在 Qualcomm 旗舰机导入已验证的轻量 SR/VFI 模型，测量 NPU 与 GPU 延迟
2. 将 `FramePipeline` 的 identity 路径替换为真实 SR/VFI 张量处理
3. 加入独立的帧时钟和 30→60 插帧队列
4. 使用 MediaCodec 编码短片并复用同一处理帧
5. 接入 AudioPlaybackCapture 的可用性检查和音画同步校正
