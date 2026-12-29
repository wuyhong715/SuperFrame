# SuperFrame 超帧实验室

一个面向 Android 10+ 的 MediaProjection 实时画面增强原型。应用请求系统授权后捕获整屏或单个 App 画面，在本机通过统一的 LiteRT 后端接口进行超分与插帧处理，再在应用自己的窗口中回显。

## 当前实现

- MediaProjection 前台服务，包含 `FOREGROUND_SERVICE_MEDIA_PROJECTION` 权限和持续通知
- Android 14+ 可使用系统的单 App 窗口选择，Android 10+ 支持整屏捕获
- `ImageReader` → `Bitmap` → Compose 预览的完整帧桥接
- NPU 优先、GPU 回退的 LiteRT 后端选择器
- Qualcomm LiteRT NPU runtime、LiteRT GPU runtime 已接入 Gradle
- P0 模型按型号独立放在 `filesDir/models/p0/*.tflite`，默认 QuickSRNetLarge w8a8
- LiteRT 预处理固定为 RGB uint8 `[1,128,128,3]`，输出为 RGB uint8 `[1,512,512,3]`
- VFI 已接入双帧管线，支持 RIFE v4.6、RIFE v4.22-lite 和 IFRNet-S ANVIL 风格 INT8 残差部署包
- VFI 先用 Vulkan compute 做双帧缩放与 RGBA→RGB 打包，再按 NPU→GPU 顺序运行 LiteRT。IFRNet-S 的部署输出是 NPU INT8 残差，基准帧合成留在 Kotlin 侧
- P0 模型支持应用内 HTTPS 下载，下载包固定 SHA-256 并在安装前校验 TFLite `TFL3` 标识
- 捕获会话记录 CSV 性能日志，包含模型、后端、推理耗时、内存 PSS、热状态和窗口尺寸，可从应用内导出
- 未安装模型时进入原始帧演示模式，用于验证授权、捕获、旋转和回显链路
- 单元测试验证后端优先级、P0 模型目录和默认能力，Compose 仪器测试验证首屏控件

P0 模型可以通过应用内 HTTPS 下载，也可以通过系统文件选择器导入。应用会把模型写入临时文件后原子替换，并记录当前选中的型号。LiteRT 会话在捕获线程创建、warm-up、推理和关闭，输入输出 buffer 在会话内复用。

## 构建

```bash
cd SuperFrame
./gradlew --no-daemon --no-parallel --max-workers=1 :app:assembleDebug
```

工程的 `gradle.properties` 将 Gradle 最大堆内存限制为 2G。构建产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 运行

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell monkey -p com.example.superframe 1
```

点击“开始捕获”，在系统授权界面选择整屏或单个 App。选择完成后，画面会进入本应用的实时预览区域。点击“停止”或撤销系统授权即可结束捕获。

## 模型接入点

`processing/EnhancementBackend.kt` 提供 `BackendSelector` 和 `EnhancementBackend`。选择顺序固定为 NPU、GPU。模型下载器从 Qualcomm AI Hub Models 0.70.0 的固定 HTTPS 地址下载 zip，校验 SHA-256 后只提取预期的 `.tflite` 文件并写入以下路径：

```text
/data/data/com.example.superframe/files/models/p0/quicksrnetlarge.tflite
```

首版 P0 模型契约已经冻结在 `P0ModelCatalog` 和 `SrBitmapPreprocessor`。模型会话在服务生命周期内复用，不应每帧重新编译。VFI 使用独立的双帧队列，Qualcomm AI Hub 0.70.0 目录本身没有可直接替代的 VFI 模型。

Qualcomm AI Hub Models 的全量目录、超分资产和分层接入建议见 [`docs/qaihub-sr-model-selection.md`](docs/qaihub-sr-model-selection.md)。首版默认候选是 QuickSRNetLarge w8a8，QuickSRNetMedium 和 QuickSRNetSmall 用作温控降级档。

VFI 模型选型和接入约束见 [`docs/vfi-model-selection.md`](docs/vfi-model-selection.md)，部署包转换契约见 [`docs/vfi-deployment.md`](docs/vfi-deployment.md)。AI Hub Models 0.70.0 没有现成 VFI 资产，仓库中的模型目录是部署包命名和运行时契约，不能把原始 `.pkl` 或 checkpoint 直接改名导入。ANVIL-S 的 H.264 运动矢量优化只适合后续自有播放器路线，当前 MediaProjection 版本使用 ANVIL 风格的 Vulkan 预处理加 NPU INT8 残差合成。

可信源仓库、checkpoint 下载方式、镜像校验和转换记录模板见 [`docs/vfi-model-sources.md`](docs/vfi-model-sources.md) 与 [`docs/vfi-conversion.md`](docs/vfi-conversion.md)。可执行的源权重拉取脚本是 [`scripts/pull_vfi_source_models.sh`](scripts/pull_vfi_source_models.sh)。

0.1.0 发布门禁和剩余阻塞项见 [`docs/beta-readiness.md`](docs/beta-readiness.md)。当前构建包含浅色 iOS 风格界面、细分增强范围控制和 v1/v2/v3 签名配置。签名流程见 [`docs/release-signing.md`](docs/release-signing.md)，正式对外分发仍需要真实模型交付和目标旗舰机验证。

## 已知边界

- DRM 或 `FLAG_SECURE` 内容可能显示黑屏
- MediaProjection 结果只能在本应用窗口回显，无法透明替换其他应用的原始 Surface
- NPU delegate 依赖芯片厂商和模型算子覆盖，非 Qualcomm 设备会先进入 GPU 探测
- 模型权重按需导入，不打包进 APK。VFI 需要经过固定 shape、NHWC、W8A8 转换，原始 checkpoint 不可直接使用
- P0 下载依赖网络，VFI 目前仍需导入经过转换的部署包
- 短片编码导出和音频回放捕获将在当前帧管线之上接入 MediaCodec
- 实体旗舰机上的持续帧率、温升、功耗和 NPU 兼容性仍需 P0 设备矩阵验证

## 验证命令

```bash
./gradlew --no-daemon --no-parallel --max-workers=1 :app:testDebugUnitTest
./gradlew --no-daemon --no-parallel --max-workers=1 :app:lintDebug
./gradlew --no-daemon --no-parallel --max-workers=1 :app:assembleDebug
```
