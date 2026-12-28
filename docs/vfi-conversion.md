# VFI 源权重转换记录模板

该文档描述从可信源权重到 Android LiteRT 部署包的最小可审计流程。它不把未经转换的 RIFE 或 IFRNet checkpoint 当成可运行模型。

## 固定契约

| 项目 | 值 |
| --- | --- |
| batch | `1` |
| 输入 | NHWC RGB `uint8 [1,256,448,6]` |
| 输入排列 | `first.R,G,B,second.R,G,B` |
| 时间点 | `t=0.5` |
| RIFE 输出 | RGB `uint8 [1,256,448,3]` |
| IFRNet-S 输出 | signed INT8 residual `[1,256,448,3]`，由 Kotlin 合成到两帧均值 |
| 量化 | W8A8，记录每个张量的 scale/zero point |

## 转换步骤

1. 记录 `VfiSourceCatalog` 中的来源 URL、源仓库 commit 和原始文件 SHA256。
2. 在 PyTorch 参考实现中固定尺寸和 `t=0.5`，保存一组输入、输出与版本信息。
3. 导出 ONNX 时禁止动态 shape。将 `warp`、`grid_sample` 或 bilinear 子图标记为 GPU 路径，不能假设 NPU 委托支持。
4. RIFE 先作为 GPU/reference baseline。IFRNet-S 需要训练或蒸馏一个只含 `Conv 3x3 + ReLU` 的 residual head，不能把 PReLU、LayerNorm、GELU、SCA 或 DWConv 放入 NPU 主图。
5. 转成 NHWC W8A8 LiteRT FlatBuffer，检查文件头为 `TFL3`，并记录输入输出 shape、dtype、量化参数。
6. 用相同输入对比 PyTorch、ONNX 和 LiteRT 输出，保存最大绝对误差、PSNR 和失败样本。
7. 在 Qualcomm 旗舰机上分别跑 NPU、GPU、CPU，记录委托覆盖率、平均/p95 延迟、温度、内存和丢帧率。
8. 只有通过上述检查，才把最终文件复制到 `models/vfi/` 并用应用导入器安装。

## 转换记录

每个模型单独建立一份记录，至少包含：

```text
model_id:
source_repository_commit:
source_artifact_sha256:
converter_version:
calibration_dataset:
onnx_sha256:
litert_sha256:
input_contract:
output_contract:
npu_delegate_coverage:
unsupported_ops:
reference_error_max:
device_and_os:
date_utc:
```
