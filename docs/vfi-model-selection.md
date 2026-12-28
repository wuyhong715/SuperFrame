# VFI 模型选型与 P0 接入建议

## 结论

Qualcomm AI Hub Models `0.70.0` 的 285 个模型目录没有可直接下载的 Video Frame Interpolation 模型。VFI 需要走自有模型导出、AI Hub Workbench 编译与真机 profiling 流程。

针对当前 SuperFrame 的 MediaProjection 实时预览，建议采用双轨方案。

1. 以 `IFRNet-S` 作为 LiteRT 转换 Spike，验证两帧 RGB 输入、`t=0.5` 输出和 GPU/NPU 算子覆盖
2. 以 `RIFE 4.22.lite` 作为画质与时序基线，先用 360p 或 480p 内部处理分辨率
3. 将 `ANVIL-S` 保留为 Qualcomm 专项研究候选。它的 NPU 性能最好，但依赖 H.264 解码器运动矢量，不能直接接收当前 MediaProjection 的 RGBA 帧

首版默认接入建议为 `IFRNet-S → RIFE-lite → 复制上一帧`。如果 IFRNet 的 warp 算子不能在 LiteRT Qualcomm NPU 上完整委托，GPU 回退只用于旗舰设备验证，不能把它当作中端机方案。

## 候选分层

| 层级 | 模型 | 适配度 | 优点 | 主要风险 | 建议用途 |
| --- | --- | --- | --- | --- | --- |
| P0 Spike | IFRNet-S | 高 | 官方实现强调轻量和快速，论文报告参数量与计算量低于同类，仓库提供 ncnn Vulkan 实现 | 仍包含光流与 warp，LiteRT w8a8 和 NPU 全委托需要实测 | 当前项目首个转换候选 |
| P0 Baseline | RIFE 4.22.lite | 中高 | 2× 插帧、任意时间点、生态成熟，MIT 代码许可 | `grid_sample`、循环光流状态和 INT8 量化会影响 NPU 覆盖，可能需要 GPU 或降分辨率 | 画质、时序和失败回退基线 |
| P0 Qualcomm 专项 | ANVIL-S | 条件适配 | 855K 参数，公开数据给出 Snapdragon 8 Gen 3 HTP INT8 12.8 ms，端到端中位 28.4 ms | 依赖 H.264 宏块运动矢量。MediaProjection 不提供源视频码流和运动矢量 | 自有播放器或 H.264 解码管线的专项路线 |
| P1 画质 | FILM | 低 | 大运动画质强，单网络结构 | TensorFlow 2 参考实现较重，仓库已归档，移动 NPU 转换成本高 | 离线导出和画质上限对照 |
| 排除 | DAIN、Super SloMo、ABME、EMA-VFI | 低 | 研究指标或大运动能力有价值 | 依赖深度、复杂光流、金字塔或大模型，难以满足实时端侧预算 | 不进入首版 |

## 为什么不直接选 ANVIL-S

ANVIL 的核心收益来自解码器已经生成的 H.264 motion vectors。它先用运动矢量做预对齐，再把残差交给纯卷积 INT8 网络。公开 Android demo 通过 FFmpeg H.264 软解导出运动矢量，并使用 QNN HTP、Vulkan 和 CPU 三段流水线。

当前 SuperFrame 的输入是 `MediaProjection → ImageReader → RGBA Bitmap`。这条链路只有显示结果，没有原始 H.264 码流和宏块运动矢量。直接把 ANVIL-S 当作两帧 RGB 模型会缺少它的关键输入，公开指标不能迁移到当前应用。

如果未来增加自有播放器，能够控制 H.264 软解和运动矢量导出，可以单独建立 ANVIL 播放器分支。它不应阻塞当前 MediaProjection 产品线。

## IFRNet-S 与 RIFE-lite 的决策规则

### IFRNet-S 先做转换 Spike

- 输入固定为两帧 `RGB uint8` 或 `RGB float16`
- 输出一帧 `RGB uint8` 或 `RGB float16`
- 首次只支持 `t=0.5`，不做 4× 或任意时间点
- 内部处理尺寸从 `360p` 开始，再验证 `480p` 和 `720p`
- 优先导出无动态 shape 的 ONNX，再转换成 LiteRT
- 记录 `grid_sample`、`resize`、`concat`、`warp` 的算子委托情况

### RIFE-lite 作为基线

- 以官方 `4.22.lite` 或对应轻量版本为准，保留原始许可证和权重来源
- 只启用 2× 插帧，先固定 `t=0.5`
- 将 IFNet、上下文特征和融合网络拆成可观察的子图
- 任何不能在 NPU 上委托的 warp 子图都要单独计时
- 如果 NPU 仅覆盖部分图，优先比较完整 GPU 与混合执行的端到端耗时

## 与当前超分管线的组合顺序

建议将 VFI 和 SR 作为两个独立阶段，避免把两个模型融合成一个不可替换的图。

```text
捕获帧 A ─┐
          ├─ 帧时间戳与重复帧检测 ─ VFI(t=0.5) ─┐
捕获帧 B ─┘                                     ├─ P0 SR ─ 预览
                                               └─ 原始帧 A/B 直接进入 SR
```

实现上应保持三帧队列 `previous / current / pending`. 只有检测到内容帧确实从 A 变为 B 时才生成中间帧。MediaProjection 可能以 60 Hz 回调同一段 30 fps 视频的重复画面，不能对每次回调盲目插帧。

推荐的调度顺序如下。

1. 先用时间戳和轻量差分判断当前帧是否是新内容帧
2. 新内容帧到达后，将上一内容帧和当前内容帧提交给 VFI
3. VFI 结果和当前帧进入 SR 阶段
4. 处理超过显示预算时丢弃过期中间帧，保留最新内容帧
5. 温度或连续超时触发时，从 IFRNet-S/RIFE-lite 降到复制帧模式

## Qualcomm AI Hub 验证门槛

自有 VFI 模型不应仅凭桌面 GPU FPS 接入。每个候选都需要上传固定输入形状的模型，并在 Samsung Galaxy S24 Ultra 或 S25 上分别跑 NPU、GPU 和 CPU 对照。

最低通过条件如下。

| 指标 | P0 门槛 |
| --- | ---: |
| 2× VFI 结构正确率 | 与 PyTorch/ONNX 参考输出逐像素误差通过阈值 |
| NPU 图覆盖 | 目标 Qualcomm 旗舰机达到 95% 以上算子或完整主图委托 |
| 单帧模型推理 | 720p 内部处理目标小于 16 ms，1080p 目标小于 25 ms |
| 端到端新增延迟 | 30→60 链路中位数小于 33.3 ms |
| 连续运行 | 30 分钟无崩溃，记录温度、丢帧率和 p95/p99 延迟 |
| 量化质量 | Vimeo90K、SNU-FILM Hard 和短视频自建集分别记录 PSNR、SSIM、LPIPS、tOF 与 warp error |

AI Hub 官方支持从自有模型导出、编译、下载和真机 profiling。VFI 模型应沿用这一流程，保存 job ID、设备、运行时、图覆盖和每层耗时。

## 最终选型

当前项目选择 `IFRNet-S` 作为 P0 转换 Spike，`RIFE 4.22.lite` 作为质量基线，`ANVIL-S` 作为需要自有播放器和 H.264 motion-vector 管线的专项候选。没有完成 AI Hub 真机验证之前，不把任何候选标记为默认生产模型。

运行时已经提供三个固定部署包契约和导入入口，详见 [`vfi-deployment.md`](vfi-deployment.md)。当前实现把 IFRNet-S 的移动端部署包定义为 ANVIL 风格 residual graph。它使用 Vulkan 预处理双帧，NPU 运行 INT8 residual 网络，再在 Kotlin 侧完成基准帧合成。这个部署包需要重新导出或蒸馏，不能把官方 IFRNet frame-synthesis checkpoint 直接当作 residual 模型。

官方仓库、checkpoint 来源和 RIFE 镜像的固定 SHA256 见 [`vfi-model-sources.md`](vfi-model-sources.md)。源权重拉取后必须按 [`vfi-conversion.md`](vfi-conversion.md) 记录转换过程，未转换的 `.pkl`、`.pth` 不进入应用下载器。

## 参考来源

- [Qualcomm AI Hub Models catalog and export workflow](https://github.com/qualcomm/ai-hub-models/blob/main/src/README.md)
- [Qualcomm LiteRT integration](https://github.com/google-ai-edge/LiteRT/tree/main/litert/vendors/qualcomm)
- [RIFE official repository](https://github.com/hzwer/ECCV2022-RIFE)
- [RIFE ECCV 2022 paper](https://www.ecva.net/papers/eccv_2022/papers_ECCV/html/95_ECCV_2022_paper.php)
- [IFRNet official repository](https://github.com/ltkong218/IFRNet)
- [IFRNet CVPR 2022 paper](https://openaccess.thecvf.com/content/CVPR2022/html/Kong_IFRNet_Intermediate_Feature_Refine_Network_for_Efficient_Frame_Interpolation_CVPR_2022_paper.html)
- [FILM official repository](https://github.com/google-research/frame-interpolation)
- [ANVIL paper repository](https://github.com/NihilDigit/anvil)
- [ANVIL Android demo](https://github.com/NihilDigit/mpv-android-anvil)
