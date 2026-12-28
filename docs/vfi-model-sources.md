# VFI 可信来源与接入状态

本项目把“源模型”和“Android 可运行部署包”分开管理。源模型是 PyTorch checkpoint 或源码仓库，不能直接复制到 `models/vfi/`，也不能在应用内作为 `.tflite` 下载。只有完成固定形状、量化、算子覆盖率和参考输出校验后，才可以导入应用。

## 来源清单

| 模型 | 官方来源 | 可用 checkpoint 来源 | 许可 | 当前状态 |
| --- | --- | --- | --- | --- |
| RIFE v4.6 | [ECCV2022-RIFE](https://github.com/hzwer/ECCV2022-RIFE) 与 [Practical-RIFE](https://github.com/hzwer/Practical-RIFE) | [RIFE_v4.6.zip 镜像](https://huggingface.co/Bash2X/RIFE-Models/resolve/main/RIFE_v4.6.zip) | MIT | 镜像已固定 SHA256，仍需转换 |
| RIFE v4.22-lite | [Practical-RIFE](https://github.com/hzwer/Practical-RIFE) | [官方 Google Drive](https://drive.google.com/file/d/1Smy6gY7BkS_RzCjPCbMEy-TsX8Ma5B0R/view?usp=sharing)，[备用镜像](https://huggingface.co/Bash2X/RIFE-Models/resolve/main/RIFE_v4.22.lite.zip) | MIT | 官方 README 明确列为轻量模型，官方压缩包已验证 SHA256 `5e123e7a…5cf840`，仍需转换 |
| IFRNet-S | [IFRNet](https://github.com/ltkong218/IFRNet) | [官方 Dropbox 共享目录](https://www.dropbox.com/sh/hrewbpedd2cgdp3/AADbEivu0-CKDQcHtKdMNJPJa?dl=0) | MIT | 官方目录需要人工确认文件与 SHA256，仍需转换 |

仓库中的 `VfiSourceCatalog` 与 `scripts/pull_vfi_source_models.sh` 保存上述来源和校验策略，并固定了当前审查过的源码 commit。RIFE 镜像是社区维护的非官方镜像，只能通过 `VFI_SOURCE_MODE=mirror` 显式启用。IFRNet 没有登记未经审查的第三方镜像。

当前源码 commit 为 `ECCV2022-RIFE@5d8adbdd40e12c2c8f91930eff838aebe561c086`、`Practical-RIFE@0ad9b77d61b63121219e605f0c00649ad0` 和 `IFRNet@b117bcafcf074b2de756b882f8a6ca02c3169bfe`。转换记录应继续保存实际使用的 commit，即使上游仓库之后发生更新。

## 为什么不直接在 App 中下载这些源权重

- RIFE 权重通常是 `flownet.pkl`，IFRNet 是 `.pth`。它们不是 LiteRT FlatBuffer。
- IFRNet 原始图包含 PReLU、warp/bilinear 等算子，不能直接宣称符合 NPU INT8 ANVIL 合同。
- 应用下载器只接受 `TFL3` FlatBuffer，并对部署包做 SHA256 和原子替换。源模型应在构建环境转换后，再通过同一导入器接入。

## 拉取和记录

```bash
# 默认只使用官方来源。RIFE v4.6 若没有稳定官方权重直链会明确跳过。
./scripts/pull_vfi_source_models.sh

# 显式允许使用固定 SHA256 的 Hugging Face 镜像来取得 RIFE 权重。
VFI_SOURCE_MODE=mirror ./scripts/pull_vfi_source_models.sh
```

脚本把文件放入 `models/vfi/source/`，输出每个文件的 SHA256，不会把它们打进 APK。下载 IFRNet Dropbox 共享目录时，需要把最终选中的 checkpoint 文件名和 SHA256 补到转换记录中。

如果已经从官方 Dropbox 目录审查出稳定的单文件 URL，可以显式传入 `IFRNET_SOURCE_URL`、`IFRNET_SOURCE_FILE` 和 `IFRNET_SOURCE_SHA256`，脚本会在写入前校验摘要。脚本不会自行猜测 Dropbox 文件名或接受未固定摘要的 IFRNet 文件。

## 生产接入门槛

每个模型需要保留来源 URL、仓库 commit、原始 checkpoint SHA256、转换工具版本、校准数据集摘要、最终 `.tflite` SHA256 和 Qualcomm NPU 委托报告。未满足这些记录前，模型在应用中必须保持“待导入部署包”状态。
