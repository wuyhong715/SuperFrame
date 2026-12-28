#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cli="${QAI_HUB_MODELS_CLI:-${project_root}/.qaihub-venv/bin/qai-hub-models}"
version="${QAIHM_VERSION:-0.70.0}"
output_root="${QAIHM_OUTPUT_DIR:-${project_root}/models/qaihub/v${version}}"

if [[ ! -x "${cli}" ]]; then
  echo "qai-hub-models CLI not found at ${cli}" >&2
  echo "Install qai-hub-models-cli into the project virtual environment first." >&2
  exit 2
fi

mkdir -p "${project_root}/docs" "${output_root}"
"${cli}" models --version "${version}" --json > "${project_root}/docs/qaihub-model-catalog-v${version}.json"

fetch_asset() {
  local model="$1"
  local runtime="$2"
  local precision="$3"
  local chipset="${4:-}"
  local dir="${output_root}/${model}/${runtime}/${precision}"
  if [[ -n "${chipset}" ]]; then
    dir="${dir}/${chipset}"
    "${cli}" fetch "${model}" --version "${version}" --runtime "${runtime}" \
      --precision "${precision}" --chipset "${chipset}" --output-dir "${dir}"
  else
    "${cli}" fetch "${model}" --version "${version}" --runtime "${runtime}" \
      --precision "${precision}" --output-dir "${dir}"
  fi
}

# LiteRT assets used by the Android preview path.
fetch_asset esrgan tflite float
for spec in \
  "quicksrnetlarge tflite float" "quicksrnetlarge tflite w8a8" \
  "quicksrnetmedium tflite float" "quicksrnetmedium tflite w8a8" \
  "quicksrnetsmall tflite float" "quicksrnetsmall tflite w8a8" \
  "real_esrgan_general_x4v3 tflite float" "real_esrgan_general_x4v3 tflite w8a8" \
  "real_esrgan_x4plus tflite float" "real_esrgan_x4plus tflite w8a8" \
  "sesr_m5 tflite float" "sesr_m5 tflite w8a8" \
  "srgan tflite float" "srgan tflite w8a8" \
  "xlsr tflite float" "xlsr tflite w8a8"; do
  read -r model runtime precision <<< "${spec}"
  fetch_asset "${model}" "${runtime}" "${precision}"
done

# Qualcomm runtime assets for temporal and stereo candidates.
fetch_asset basicvsr_pp qnn_dlc float
fetch_asset basicvsr_pp qnn_dlc w8a8
for precision in float w8a16; do
  fetch_asset nafssr qnn_context_binary "${precision}" qualcomm-snapdragon-8-elite-for-galaxy
  fetch_asset nafssr precompiled_qnn_onnx "${precision}" qualcomm-snapdragon-8-elite-for-galaxy
done

echo "Catalog written to docs/qaihub-model-catalog-v${version}.json"
echo "Assets written to ${output_root}"
