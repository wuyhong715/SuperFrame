# VFI 部署包转换契约

仓库运行时已经接入三个 VFI 名称，但不在 APK 或 Git 中打包第三方权重。应用只能导入经过转换的 LiteRT FlatBuffer。RIFE 的 `flownet.pkl` 和 IFRNet 的原始 checkpoint 不能直接改名为 `.tflite`，导入器会检查 FlatBuffer 的 `TFL3` 标识并拒绝这类文件。

## 固定部署包

| 运行时型号 | 文件名 | 输入 | 输出 | 运行时路径 |
| --- | --- | --- | --- | --- |
| RIFE v4.6 | `rife-v46-w8a8.tflite` | RGB uint8 `[1,256,448,6]` | midpoint RGB uint8 `[1,256,448,3]` | NPU，失败时 GPU |
| RIFE v4.22-lite | `rife-v422-lite-w8a8.tflite` | RGB uint8 `[1,256,448,6]` | midpoint RGB uint8 `[1,256,448,3]` | NPU，失败时 GPU |
| IFRNet-S ANVIL | `ifrnet-s-anvil-int8.tflite` | RGB uint8 `[1,256,448,6]` | signed INT8 residual `[1,256,448,3]` | NPU，失败时 GPU |

输入的 6 个通道按 `first.R, first.G, first.B, second.R, second.G, second.B` 排列。量化输入的 scale 是 `1/255`，zero point 是 `0`。IFRNet-S 的 residual 使用每通道 1 LSB 作为合成增量，基准图是两帧的逐像素均值。这个 residual graph 是 ANVIL 风格的移动端部署变体，不等同于论文或官方仓库中的原始 frame-synthesis graph。

## 导出步骤

1. 从 RIFE/IFRNet 官方仓库取得源代码和 checkpoint，并保留各自许可证、commit 和 SHA-256。
2. 在 Python 参考实现中固定 `t=0.5`、batch 为 1、空间尺寸为 `448×256`，先用 PyTorch 或 ONNX 对齐输出。
3. 导出 ONNX 时消除动态 shape。将 `grid_sample` 或 warp 单独标记为 GPU 子图，不能假设它会被 Qualcomm NPU 委托。
4. 对 ANVIL 变体，使用 IFRNet-S 作为 teacher，训练或蒸馏只包含 `Conv 3×3 + ReLU` 的 residual head。不要把 LayerNorm、GELU、PReLU、SCA 或 DWConv 放入 NPU 子图。
5. 转换成 NHWC、W8A8 LiteRT FlatBuffer，并检查 input/output tensor 的 shape、dtype、scale 和 zero point。
6. 将产物复制到 `models/vfi/`，通过应用的系统文件选择器导入。建议在导入前记录 SHA-256 和转换工具版本。

## 验收门槛

- LiteRT interpreter 能在 CPU 上运行，输出与 PyTorch/ONNX 参考逐像素误差在量化阈值内
- NPU 编译成功且主图覆盖率达到 95% 以上，未委托算子必须列出
- Qualcomm 旗舰机上分别记录 NPU、GPU 和 CPU 延迟、p95、温度、功耗和丢帧率
- 连续 30 分钟运行无崩溃，VFI 失败时自动降级到单帧 SR
- RIFE frame 输出与 IFRNet residual 输出不能混用文件名。运行时会按目录中的固定文件名选择契约

当前仓库不声称已经包含真实的 RIFE/IFRNet 转换权重。完成上述转换和 AI Hub 真机 profiling 后，才可以把对应部署包标记为生产默认模型。
