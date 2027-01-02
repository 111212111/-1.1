#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ASSET_DIR="$ROOT/ocr-sdk/src/main/assets/models"
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT
PADDLEOCR_SOURCE_COMMIT="5cf92330404ea5860077b488557bdce2268e980e"
DICT_BASE="https://raw.githubusercontent.com/PaddlePaddle/PaddleOCR/${PADDLEOCR_SOURCE_COMMIT}/ppocr/utils/dict"

fetch_model() {
  local profile="$1"
  local kind="$2"
  local model="PP-OCRv6_${profile}_${kind}"
  local url="https://paddle-model-ecology.bj.bcebos.com/paddlex/official_inference_model/paddle3.0.0/${model}_onnx_infer.tar"
  local archive="$WORK_DIR/${model}.tar"
  local extracted="$WORK_DIR/${model}"
  local destination="$ASSET_DIR/${profile}"

  mkdir -p "$extracted" "$destination"
  curl --fail --location --retry 3 --connect-timeout 20 "$url" --output "$archive"
  if tar --list --file "$archive" | grep -Eq '(^/|(^|/)\.\.(/|$))'; then
    echo "Unsafe archive path in $model" >&2
    exit 1
  fi
  tar --extract --file "$archive" --directory "$extracted" --no-same-owner
  local onnx
  onnx="$(find "$extracted" -type f -name inference.onnx -print -quit)"
  if [[ -z "$onnx" ]]; then
    echo "No inference.onnx found in $model archive" >&2
    exit 1
  fi
  cp "$onnx" "$destination/$kind.onnx"
  local yml
  yml="$(find "$extracted" -type f -name inference.yml -print -quit)"
  if [[ "$kind" == "rec" ]]; then
    if [[ -z "$yml" || ! -s "$yml" ]]; then
      echo "Recognition model config inference.yml is missing for $model" >&2
      exit 1
    fi
    cp "$yml" "$destination/rec-inference.yml"
  fi
  if [[ "$kind" == "rec" ]]; then
    local dict_name
    if [[ "$profile" == "tiny" ]]; then
      dict_name="ppocrv6_tiny_dict.txt"
    else
      dict_name="ppocrv6_dict.txt"
    fi
    curl --fail --location --retry 3 --connect-timeout 20 \
      "$DICT_BASE/$dict_name" --output "$destination/charset.txt"
    if [[ ! -s "$destination/charset.txt" ]]; then
      echo "Empty character dictionary for $model" >&2
      exit 1
    fi
  fi
}

for profile in tiny small; do
  fetch_model "$profile" det
  fetch_model "$profile" rec
done

echo "PP-OCRv6 Tiny and Small ONNX models installed in $ASSET_DIR"
