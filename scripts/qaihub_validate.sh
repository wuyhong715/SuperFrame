#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cli="${QAI_HUB_CLI:-${project_root}/.qaihub-venv/bin/qai-hub}"
model="${QAI_HUB_MODEL:-${project_root}/models/vdsr_256_fp16.tflite}"
device="${1:-}"
inference_options="${QAI_HUB_INFERENCE_OPTIONS:- --compute_unit npu}"

if [[ ! -x "${cli}" ]]; then
  echo "qai-hub CLI not found at ${cli}" >&2
  echo "Create the project venv and install qai-hub first." >&2
  exit 2
fi

if [[ ! -f "${HOME}/.qai_hub/client.ini" ]]; then
  echo "AI Hub is not configured. Configure it without committing the token:" >&2
  echo "  ${cli} configure --api_token \"\$QAI_HUB_API_TOKEN\"" >&2
  exit 2
fi

if [[ ! -f "${model}" ]]; then
  echo "Model file not found: ${model}" >&2
  exit 2
fi

echo "Available Qualcomm AI Hub devices"
"${cli}" list-devices

if [[ -z "${device}" ]]; then
  echo >&2
  echo "Choose a device from the list, then run:" >&2
  echo "  $0 \"<device name>\"" >&2
  exit 0
fi

echo "Submitting profiling inference job for ${device}"
"${cli}" submit-inference-job \
  --model "${model}" \
  --device "${device}" \
  --inference_options "${inference_options}" \
  --profiling \
  --wait
