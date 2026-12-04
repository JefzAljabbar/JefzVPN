#!/usr/bin/env bash
# Build xray-core (Go) + hev-socks5-tunnel (NDK) dari source -> app/src/main/jniLibs/arm64-v8a
set -euo pipefail

XRAY_TAG="${XRAY_TAG:-main}"
HEV_TAG="${HEV_TAG:-main}"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JNI_DIR="$ROOT_DIR/app/src/main/jniLibs"
WORK_DIR="$(mktemp -d)"

declare -A GOARCH_MAP=(
  [arm64-v8a]="arm64"
)

echo ">> Clone Xray-core @ $XRAY_TAG"
git clone --depth 1 --branch "$XRAY_TAG" https://github.com/XTLS/Xray-core.git "$WORK_DIR/xray-core"

echo ">> Clone hev-socks5-tunnel @ $HEV_TAG (recursive)"
git clone --depth 1 --recursive --branch "$HEV_TAG" https://github.com/heiher/hev-socks5-tunnel.git "$WORK_DIR/hev-socks5-tunnel"

for abi in "${!GOARCH_MAP[@]}"; do
  arch="${GOARCH_MAP[$abi]}"
  mkdir -p "$JNI_DIR/$abi"

  echo ">> Build xray-core untuk $abi (GOARCH=$arch)"
  (
    cd "$WORK_DIR/xray-core"
    export GOOS=android GOARCH="$arch" CGO_ENABLED=0
    [ "$arch" = "arm" ] && export GOARM=7
    go build -o "$JNI_DIR/$abi/libxray.so" -trimpath -buildvcs=false \
      -ldflags="-s -w -buildid= -checklinkname=0" -v ./main
  )


  chmod +x "$JNI_DIR/$abi/libxray.so"
done

# ---- hev-socks5-tunnel via ndk-build ----
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_LATEST_HOME:-}}"
if [ -z "$NDK" ] || [ ! -x "$NDK/ndk-build" ]; then
  SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
  NDK="$SDK/ndk/$(ls "$SDK/ndk" | sort -V | tail -1)"
fi
echo ">> NDK: $NDK"

HEV_BUILD="$WORK_DIR/hevbuild"
mkdir -p "$HEV_BUILD/jni"
mv "$WORK_DIR/hev-socks5-tunnel" "$HEV_BUILD/jni/hev-socks5-tunnel"
cat > "$HEV_BUILD/jni/Android.mk" <<'MK'
include $(call all-subdir-makefiles)
MK
mkdir -p "$HEV_BUILD/jni/jefztun"
cp "$ROOT_DIR/scripts/native/jefztun.c" "$ROOT_DIR/scripts/native/Android.mk" "$HEV_BUILD/jni/jefztun/"
cat > "$HEV_BUILD/jni/Application.mk" <<'MK'
APP_OPTIM := release
APP_PLATFORM := android-24
APP_ABI := arm64-v8a
APP_CFLAGS := -O3 -DPKGNAME=hev/htproxy -DCLSNAME=TProxyService
APP_SUPPORT_FLEXIBLE_PAGE_SIZES := true
MK

echo ">> Build hev-socks5-tunnel (ndk-build)"
(
  cd "$HEV_BUILD"
  "$NDK/ndk-build" NDK_PROJECT_PATH=. APP_BUILD_SCRIPT=jni/Android.mk \
    NDK_APPLICATION_MK=jni/Application.mk -j"$(nproc)"
)
mkdir -p "$JNI_DIR/arm64-v8a"
cp "$HEV_BUILD/libs/arm64-v8a/libhev-socks5-tunnel.so" "$HEV_BUILD/libs/arm64-v8a/libjefztun.so" "$JNI_DIR/arm64-v8a/"

rm -rf "$WORK_DIR"
echo ">> Selesai. Xray + hev-socks5-tunnel siap dipaketkan ke APK."
