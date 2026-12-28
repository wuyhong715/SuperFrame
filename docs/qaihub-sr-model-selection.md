# Qualcomm AI Hub 模型全量目录与接入分层

## 拉取范围

AI Hub Models release `0.70.0` 当前目录包含 285 个模型。完整目录索引保存在 `docs/qaihub-model-catalog-v0.70.0.json`。它包含模型 ID、领域、用例、支持的 Qualcomm 芯片组、运行时和标签。

针对 SuperFrame 的短视频超分场景，目录中有 11 个 `Super Resolution` 模型。LiteRT/QAIRT 可部署资产已经下载到 `models/qaihub/v0.70.0/`，总大小约 162 MiB。BasicVSR++ 的 QAIRT DLC 和 NAFSSR 面向 Snapdragon 8 Elite for Galaxy 的 QNN 资产也已下载，总大小约 179 MiB。

11 个超分模型的技术细节、数值基准和 S25 TFLite 性能快照保存在 `docs/qaihub-sr-model-details-v0.70.0.json`。

模型二进制被 `.gitignore` 忽略，不会推送到仓库。重新拉取可以运行：

```bash
./scripts/pull_qaihub_sr_models.sh
```

本次资产由 AI Hub Models `0.70.0` 发布，CLI 显示的验证工具版本是 QAIRT `2.51.0.260929181845` 和 LiteRT `1.4.2`。部署时应尽量保持这些版本，避免算子兼容和数值差异。

## 目标约束

- MediaProjection 实时预览
- Android 10+，旗舰机先行
- NPU 优先，GPU 回退
- 首版需要超分和 30→60 插帧
- 重点是短视频画质和持续帧率

## 分层结论

### P0 默认实时超分

| 模型 | 量化资产 | S25 TFLite NPU 推理 | 峰值内存 | PSNR 参考 | 结论 |
| --- | --- | ---: | ---: | ---: | --- |
| QuickSRNetLarge | w8a8 | 0.382 ms | 33 MB | 33.24 dB | 默认旗舰档，画质最高且仍有实时余量 |
| QuickSRNetMedium | w8a8 | 0.221 ms | 24 MB | 32.78 dB | 中档和温控降级档 |
| QuickSRNetSmall | w8a8 | 0.204 ms | 24 MB | 32.52 dB | 低功耗和中端机首选 |
| XLSR | w8a8 | 0.213 ms | 31 MB | 32.57 dB | 极小权重的备用模型 |

QuickSRNetLarge 是首版默认候选。它的 w8a8 文件约 462 KB，S25 上 35 层全部运行于 NPU。QuickSRNetMedium 和 Small 可作为温度、功耗或掉帧时的动态降级策略。XLSR 只有约 45.6 KB，适合模型包大小极敏感的设备。

QuickSRNetLarge w8a8 的 LiteRT 契约已经从 release metadata 验证。输入是 RGB `uint8` 的 `[1,128,128,3]`，输入量化 scale 是 `1/255`。输出是 RGB `uint8` 的 `[1,512,512,3]`，输出量化 scale 同样是 `1/255`。这意味着当前 Android 管线需要增加 128×128 取样、RGB 转换和 4×输出回采样，不能直接把任意屏幕帧尺寸传入模型。

项目自己的 AI Hub job `jpe9oznvg` 已在 Samsung Galaxy S24 Ultra、Android 14、Snapdragon 8 Gen 3 上完成验证。35 层全部运行于 NPU，估算推理时间为 `0.502 ms`，warm load 为 `162.202 ms`，峰值内存约 `128.58 MB`。该结果来自随机输入的 profiling job，端到端预处理、回显和编码耗时仍需在实体手机上测量。

### P1 画质模式

| 模型 | 量化资产 | S25 TFLite NPU 推理 | 峰值内存 | 参考指标 | 结论 |
| --- | --- | ---: | ---: | ---: | --- |
| Real-ESRGAN-General-x4v3 | w8a8 | 0.928 ms | 40 MB | 27.1 dB | 处理噪声和真实场景，适合高质量模式 |
| SRGAN | w8a8 | 3.900 ms | 46 MB | 26.02 dB | 艺术化和感知质量实验，暂不作默认 |
| SESR-M5 | w8a8 | 0.381 ms | 32 MB | 32.57 dB | 可作为 QuickSRNetLarge 的替代基线 |

Real-ESRGAN-General-x4v3 的模型文件约 1.25 MB，性能和内存仍适合旗舰实时预览。SRGAN 的 PSNR 和延迟都不占优，先保留为实验开关。SESR-M5 与 QuickSRNet 系列功能重叠，优先级低于 QuickSRNetLarge。

### P2 视频超分研究

| 模型 | 资产形态 | 关键限制 | 结论 |
| --- | --- | --- | --- |
| BasicVSR-PlusPlus | QAIRT DLC，多组件，2 帧输入 | AI Hub 当前 TFLite 路径被禁用，组件多，不能直接接入当前 LiteRT 后端 | 保留给后续视频超分 Spike |
| NAFSSR | QNN context binary / precompiled QNN ONNX | 立体超分，需要双视图，且是设备相关 AOT 资产 | 不适合单屏 MediaProjection |
| Real-ESRGAN-x4plus | TFLite w8a8 | S25 推理 11.339 ms，峰值内存约 418 MB | 离线导出或高质量短片，不适合持续实时 |
| ESRGAN | TFLite float | S25 推理 37.650 ms，峰值内存约 350 MB | 不进入实时链路 |

## 30→60 插帧结论

AI Hub Models `0.70.0` 的 285 个模型中没有专门的 Video Frame Interpolation 模型。BasicVSR++ 是视频超分模型，不能替代 VFI。30→60 需要另行引入经过 Qualcomm NPU 验证的 RIFE、IFNet 或自有 VFI 模型，并沿用同一套 AI Hub profiling 流程验证。

## Android 接入顺序

1. 将 QuickSRNetLarge w8a8 作为 `superframe-sr` 默认模型
2. 将 QuickSRNetMedium w8a8 和 Small w8a8 注册为温控降级档
3. 将 Real-ESRGAN-General-x4v3 w8a8 注册为高质量模式
4. 在 `LiteRtBackend` 中冻结 128×128 输入、色彩预处理和输出重建契约
5. 为 30→60 单独接入 VFI 模型，不把 BasicVSR++ 当作插帧模型
6. 在同一台旗舰机上测量模型推理、预处理、后处理、回显和编码的端到端耗时

## 参考来源

- [Qualcomm AI Hub Models catalog](https://aihub.qualcomm.com/models)
- [Qualcomm AI Hub Models GitHub repository](https://github.com/qualcomm/ai-hub-models)
- [BasicVSR-PlusPlus model page](https://aihub.qualcomm.com/mobile/models/basicvsr_pp)
- [QuickSRNetLarge model page](https://aihub.qualcomm.com/mobile/models/quicksrnetlarge)
- [QuickSRNetMedium model page](https://aihub.qualcomm.com/mobile/models/quicksrnetmedium)
- [Real-ESRGAN-General-x4v3 model page](https://aihub.qualcomm.com/mobile/models/real_esrgan_general_x4v3)
