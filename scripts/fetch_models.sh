#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ASSET_DIR="$ROOT/ocr-sdk/src/main/assets/models"
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT
PADDLEOCR_SOURCE_COMMIT="5cf92330404ea5860077b488557bdce2268e980e"
DICT_BASE="https://raw.githubusercontent.com/PaddlePaddle/PaddleOCR/${PADDLEOCR_SOURCE_COMMIT}/ppocr/utils/dict"

verify_sha256() {
  local expected="$1"
  local file="$2"
  local actual
  actual="$(sha256sum "$file" | awk '{print $1}')"
  if [[ "$actual" != "$expected" ]]; then
    echo "SHA-256 mismatch for $file: expected $expected, got $actual" >&2
    exit 1
  fi
}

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
  local expected_onnx_sha
  if [[ "$profile" == "tiny" && "$kind" == "det" ]]; then
    expected_onnx_sha="193bab7a04fca699a6c82e6abb5b81bdb28177f0abd4062552b04908dafb19f8"
  elif [[ "$profile" == "tiny" && "$kind" == "rec" ]]; then
    expected_onnx_sha="9ef676d6ed3c88256a2d92c640c44f25b0c40947e111b14b8be8f594091563e6"
  elif [[ "$profile" == "small" && "$kind" == "det" ]]; then
    expected_onnx_sha="d73e0058b7a8086bbd57f3d10b8bcd4ff95363f67e06e2762b5e814fe9c9410e"
  else
    expected_onnx_sha="5435fd747c9e0efe15a96d0b378d5bd157e9492ed8fd80edf08f30d02fa24634"
  fi
  verify_sha256 "$expected_onnx_sha" "$destination/$kind.onnx"
  local yml
  yml="$(find "$extracted" -type f -name inference.yml -print -quit)"
  if [[ "$kind" == "rec" ]]; then
    if [[ -z "$yml" || ! -s "$yml" ]]; then
      echo "Recognition model config inference.yml is missing for $model" >&2
      exit 1
    fi
    cp "$yml" "$destination/rec-inference.yml"
    if [[ "$profile" == "tiny" ]]; then
      verify_sha256 "66170210bad538e83fff3c4a3867e547d6bf20b50d64b20347c4b913f3034ea1" "$destination/rec-inference.yml"
    else
      verify_sha256 "ab078671bb49f06228eadccd34f1bb501e157f7a047095ffb943ba81512c77d1" "$destination/rec-inference.yml"
    fi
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
    if [[ "$profile" == "tiny" ]]; then
      verify_sha256 "c5cbe34ef40c29c4df07ed012bf96569cb69a2d2a01a07027e9f13cb832bd9cd" "$destination/charset.txt"
    else
      verify_sha256 "b5f2bfe2bdd9448429e3e82b51c789775d9b42f2403d082b00662eb77e401c5d" "$destination/charset.txt"
    fi
  fi
}

for profile in tiny small; do
  fetch_model "$profile" det
  fetch_model "$profile" rec
done

echo "PP-OCRv6 Tiny and Small ONNX models installed in $ASSET_DIR"
