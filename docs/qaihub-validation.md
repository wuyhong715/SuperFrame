# Qualcomm AI Hub 设备验证

本项目使用 Qualcomm AI Hub CLI 做模型级设备验证。AI Hub 的托管设备由 Qualcomm 维护，CLI 提交的是 inference/profile job，不会直接控制本地 Android 手机。真实手机上的 MediaProjection、LiteRT NPU→GPU 后端和持续帧率测试仍需后续用 APK 和 ADB 单独执行。

## 安装

项目根目录下的隔离环境已经准备好。重新创建环境时运行：

```bash
cd SuperFrame
python3 -m venv .qaihub-venv
.qaihub-venv/bin/python -m pip install --upgrade pip
.qaihub-venv/bin/python -m pip install qai-hub
.qaihub-venv/bin/python -m pip install qai-hub-models-cli
```

CLI 入口是 `.qaihub-venv/bin/qai-hub`。虚拟环境已被 `.gitignore` 忽略。
模型目录 CLI 入口是 `.qaihub-venv/bin/qai-hub-models`，用于浏览和下载 Qualcomm 已发布的优化资产。

## 配置认证

在 Qualcomm AI Hub 账户设置页面创建 API token。令牌只写入当前用户的 `~/.qai_hub/client.ini`，不要写入仓库、脚本或 Gradle 配置：

```bash
export QAI_HUB_API_TOKEN='paste-token-in-this-shell-only'
cd SuperFrame
.qaihub-venv/bin/qai-hub configure --api_token "$QAI_HUB_API_TOKEN"
unset QAI_HUB_API_TOKEN
```

## 列出设备

```bash
.qaihub-venv/bin/qai-hub list-devices
```

首轮建议选择 Qualcomm 旗舰 Android 设备，并记录设备名称和 OS 版本。AI Hub 设备名称以 `list-devices` 的实际输出为准。

## 提交超分模型验证

仓库不提交二进制权重。下面的公开 VDSR LiteRT 模型用于验证 CLI 链路，下载地址和哈希如下：

```bash
mkdir -p models
curl -L --fail -o models/vdsr_256_fp16.tflite \
  https://huggingface.co/mlboydaisuke/vdsr-litert/resolve/main/vdsr_256_fp16.tflite
sha256sum models/vdsr_256_fp16.tflite
# a80acd9b89919c1ac6e7a72121fe42288f6072de8e5fd40bbadfdd7dfc2ad7ae
```

先只列设备：

```bash
./scripts/qaihub_validate.sh
```

选定设备后提交 profiling inference job。省略 `--inputs` 时，CLI 会使用随机输入并开启 profiling，适合先验证模型编译、运行时和设备延迟：

```bash
./scripts/qaihub_validate.sh "<list-devices 输出中的设备名称>"
```

脚本默认使用 NPU。需要 GPU 对照时，可以通过环境变量覆盖推理选项：

```bash
QAI_HUB_INFERENCE_OPTIONS=' --compute_unit gpu' \
  ./scripts/qaihub_validate.sh "<device name>"
```

脚本会等待 job 完成，并输出 job 状态及 profiling 结果。记录 job ID、设备、OS、运行时、总延迟和每层热点，回填到 P0 设备矩阵。验证 P0 QuickSRNetLarge 时，将 `QAI_HUB_MODEL` 指向已下载的 w8a8 `.tflite` 文件：

```bash
QAI_HUB_MODEL=models/qaihub/v0.70.0/quicksrnetlarge/tflite/w8a8/quicksrnetlarge-tflite-w8a8/quicksrnetlarge.tflite \
  ./scripts/qaihub_validate.sh "<device name>"
```

## 结果解释

- AI Hub job 成功只证明模型可在托管设备和所选运行时执行
- 它不代表 MediaProjection 捕获、音画同步或 30→60 帧调度已经通过
- 本项目仍需在实体旗舰机上用 APK 测量端到端帧耗时、温升、功耗和丢帧率
- 当前 APK 已冻结 P0 SR 的输入输出张量契约。30→60 插帧仍需独立 VFI 模型和帧队列

## 首次旗舰设备结果

2026-12-28 在 Samsung Galaxy S24 Ultra、Android 14、Snapdragon 8 Gen 3 上完成了同一 VDSR FP16 模型的 NPU 与 GPU profiling。两个 job 都使用随机输入，仅用于验证模型编译、运行时和设备性能。

| 后端 | Job ID | 层分布 | 估算推理时间 | Warm load | 峰值内存 |
| --- | --- | --- | ---: | ---: | ---: |
| NPU | `jp28xw34p` | NPU 41 层 | 5.895 ms | 171.654 ms | 174.76 MiB |
| GPU | `jp0y4jk6g` | GPU 41 层 | 45.181 ms | 92.153 ms | 115.62 MiB |

本次样本中 NPU 推理约为 GPU 的 7.66 倍。这个结果适用于当前 VDSR 图和 AI Hub 托管设备，不能直接等同于最终 SR/VFI 模型的端到端帧率。VDSR 只处理单帧亮度通道，30→60 插帧仍需独立的 VFI 模型和帧队列验证。

Job 页面如下：

- https://workbench.aihub.qualcomm.com/jobs/jp28xw34p/
- https://workbench.aihub.qualcomm.com/jobs/jp0y4jk6g/
