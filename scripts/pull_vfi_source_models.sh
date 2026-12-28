#!/usr/bin/env bash
set -euo pipefail

# Pull source checkpoints for offline conversion. These files are deliberately kept outside
# the APK. The default mode uses official URLs only. Set VFI_SOURCE_MODE=mirror explicitly to
# enable the pinned, unofficial Hugging Face RIFE mirror.

SOURCE_MODE="${VFI_SOURCE_MODE:-official}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="${VFI_SOURCE_DIR:-${ROOT_DIR}/models/vfi/source}"
mkdir -p "${OUT_DIR}"

case "${SOURCE_MODE}" in
  official|mirror) ;;
  *) echo "VFI_SOURCE_MODE must be official or mirror" >&2; exit 2 ;;
esac

command -v curl >/dev/null || { echo "curl is required" >&2; exit 1; }
command -v sha256sum >/dev/null || { echo "sha256sum is required" >&2; exit 1; }
command -v unzip >/dev/null || { echo "unzip is required" >&2; exit 1; }

download_and_verify() {
  local url="$1"
  local output="$2"
  local expected="${3:-}"
  local temporary="${output}.part"

  echo "Downloading ${url}"
  curl --fail --location --retry 3 --retry-delay 2 --proto '=https' --tlsv1.2 \
    --output "${temporary}" "${url}"
  if [[ "${output}" == *.zip ]]; then
    unzip -t "${temporary}" >/dev/null
  fi
  local actual
  actual="$(sha256sum "${temporary}" | awk '{print $1}')"
  if [[ -n "${expected}" && "${actual}" != "${expected}" ]]; then
    rm -f "${temporary}"
    echo "SHA256 mismatch for ${output}: expected ${expected}, got ${actual}" >&2
    exit 1
  fi
  mv -f "${temporary}" "${output}"
  printf '%s  %s\n' "${actual}" "${output}" | tee "${output}.sha256"
}

pull_rife() {
  local model="$1"
  local official_url="$2"
  local mirror_url="$3"
  local expected="$4"
  local output="$5"

  if [[ "${SOURCE_MODE}" == "mirror" ]]; then
    download_and_verify "${mirror_url}" "${OUT_DIR}/${output}" "${expected}"
    return
  fi
  if [[ -z "${official_url}" ]]; then
    echo "${model}: official checkpoint URL is not stable, skipped. Use VFI_SOURCE_MODE=mirror only after reviewing the mirror provenance." >&2
    return
  fi
  download_and_verify "${official_url}" "${OUT_DIR}/${output}" "${expected}"
}

# Practical-RIFE publishes this exact v4.22-lite artifact in its README.
pull_rife \
  "RIFE v4.22-lite" \
  "https://drive.google.com/uc?export=download&id=1Smy6gY7BkS_RzCjPCbMEy-TsX8Ma5B0R" \
  "https://huggingface.co/Bash2X/RIFE-Models/resolve/main/RIFE_v4.22.lite.zip" \
  "5e123e7a9951940e607353906167a903443be4303ac091d6c6a35a43e35cf840" \
  "RIFE_v4.22.lite.zip"

# The official repositories document RIFE v4.6's lineage but do not expose a stable exact
# v4.6 checkpoint URL. The mirror is pinned and opt-in so this gap is visible to reviewers.
pull_rife \
  "RIFE v4.6" \
  "" \
  "https://huggingface.co/Bash2X/RIFE-Models/resolve/main/RIFE_v4.6.zip" \
  "9ca89704081b666c781c597a76e958f3b64ce2bc6129e9b6e53ec2e55bbbfe41" \
  "RIFE_v4.6.zip"

# IFRNet's official source is a Dropbox shared directory. Do not guess a file URL or silently
# trust an archive. If a reviewed direct file URL is available, pass it explicitly and provide
# its expected digest. Otherwise print the shared directory for manual selection.
if [[ -n "${IFRNET_SOURCE_URL:-}" ]]; then
  IFRNET_SOURCE_FILE="${IFRNET_SOURCE_FILE:-IFRNet_Vimeo90K.pth}"
  download_and_verify \
    "${IFRNET_SOURCE_URL}" \
    "${OUT_DIR}/${IFRNET_SOURCE_FILE}" \
    "${IFRNET_SOURCE_SHA256:-}"
else
  cat <<'EOF'
IFRNet-S: download the selected official checkpoint from:
  https://www.dropbox.com/sh/hrewbpedd2cgdp3/AADbEivu0-CKDQcHtKdMNJPJa?dl=0
Then copy it into the source directory and record its SHA256 before conversion.
For a reviewed direct URL, set IFRNET_SOURCE_URL and IFRNET_SOURCE_SHA256 explicitly.
EOF
fi

echo "Source artifacts are in ${OUT_DIR}. They are not LiteRT deployment packs."
