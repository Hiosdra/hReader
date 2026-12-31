#!/usr/bin/env bash
set -euo pipefail

sherpa_version=2.0.4
sherpa_commit=4d40f91e0ddedf4bc7937aee5a2ca5862785a745
sherpa_aar_sha256=1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc
onnxruntime_version=1.32.0
onnxruntime_aar_sha256=8e8dbb412ed4939675a157702f0c1e3621b436a645af7f7244536ac20bfad628
ndk_revision=29.0.14206865

root="$(cd "$(dirname "$0")/.." && pwd)"
output="$(realpath -m "${1:-$root/app/libs/sherpa-onnx-$sherpa_version-arm64.aar}")"
work="$(realpath -m "${2:-$(mktemp -d)}")"
: "${ANDROID_NDK:?Set ANDROID_NDK to Android NDK $ndk_revision}"
grep -q "^Pkg.Revision = $ndk_revision\$" "$ANDROID_NDK/source.properties"
mkdir -p "$work"
cd "$work"

download() {
  curl --fail --silent --show-error --location --output "$1" "$2"
  echo "$3  $1" | sha256sum --check
}

download onnxruntime.aar \
  "https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/$onnxruntime_version/onnxruntime-android-$onnxruntime_version.aar" \
  "$onnxruntime_aar_sha256"
download sherpa-onnx.aar \
  "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$sherpa_version/sherpa-onnx-$sherpa_version.aar" \
  "$sherpa_aar_sha256"
unzip -q -o onnxruntime.aar 'headers/*' 'jni/arm64-v8a/*' -d onnxruntime

git clone --quiet --depth 1 --branch "v$sherpa_version" https://github.com/k2-fsa/sherpa-onnx.git source
cd source
test "$(git rev-parse HEAD)" = "$sherpa_commit"

export ANDROID_NDK
export SHERPA_ONNXRUNTIME_LIB_DIR="$work/onnxruntime/jni/arm64-v8a"
export SHERPA_ONNXRUNTIME_INCLUDE_DIR="$work/onnxruntime/headers"
./build-android-arm64-v8a.sh

python3 - "$work/sherpa-onnx.aar" build-android-arm64-v8a/install/lib/libsherpa-onnx-jni.so "$output" <<'PYTHON'
import sys
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

upstream, library, output = sys.argv[1:]
with ZipFile(upstream) as source, ZipFile(output, "w", ZIP_DEFLATED) as target:
    entries = {name: source.read(name) for name in source.namelist() if not name.startswith("jni/") and name[-1] != "/"}
    with open(library, "rb") as built:
        entries["jni/arm64-v8a/libsherpa-onnx-jni.so"] = built.read()
    for name in sorted(entries):
        target.writestr(ZipInfo(name), entries[name], ZIP_DEFLATED)
PYTHON
sha256sum "$output"
