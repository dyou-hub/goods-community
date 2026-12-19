#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
tools="${GOODS_ANDROID_BUILD_TOOLS:-$sdk/build-tools/35.0.0}"
python="${GOODS_PYTHON:-python3}"
if [[ -x .venv/bin/python && -z "${GOODS_PYTHON:-}" ]]; then
    python=".venv/bin/python"
fi
if [[ ! -x "$tools/aapt" || ! -x "$tools/apksigner" ]]; then
    echo "请设置 ANDROID_HOME 或 GOODS_ANDROID_BUILD_TOOLS，以便找到 Android Build Tools。" >&2
    exit 1
fi
export PYTHONPATH="$PWD/src${PYTHONPATH:+:$PYTHONPATH}"
exec "$python" scripts/publish_apk.py "${1:-../android/dist/goods-lan.apk}" --build-tools "$tools"
