#!/usr/bin/env bash
# Dijalankan oleh GitHub Actions (ada akses internet di runner-nya).
# Mengunduh binary resmi xray-core dan tun2socks (hev-socks5-tunnel) untuk tiap ABI,
# lalu menaruhnya sebagai "libxray.so" / "libtun2socks.so" di jniLibs supaya
# Android mengizinkan eksekusi langsung dari direktori app tanpa root.
set -euo pipefail

XRAY_VERSION="${XRAY_VERSION:-v25.8.3}"
TUN2SOCKS_VERSION="${TUN2SOCKS_VERSION:-v2.5.2}"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JNI_DIR="$ROOT_DIR/app/src/main/jniLibs"
TMP_DIR="$(mktemp -d)"

declare -A XRAY_ASSET=(
  [armeabi-v7a]="Xray-android-arm32-v7a.zip"
  [arm64-v8a]="Xray-android-arm64-v8a.zip"
  [x86]="Xray-android-386.zip"
  [x86_64]="Xray-android-64.zip"
)

declare -A T2S_ASSET=(
  [armeabi-v7a]="tun2socks-android-arm.so"
  [arm64-v8a]="tun2socks-android-arm64.so"
  [x86]="tun2socks-android-x86.so"
  [x86_64]="tun2socks-android-x86_64.so"
)

for abi in "${!XRAY_ASSET[@]}"; do
  mkdir -p "$JNI_DIR/$abi"

  echo ">> Mengunduh xray-core untuk $abi"
  curl -L --fail -o "$TMP_DIR/xray-$abi.zip" \
    "https://github.com/XTLS/Xray-core/releases/download/${XRAY_VERSION}/${XRAY_ASSET[$abi]}"
  unzip -o -q "$TMP_DIR/xray-$abi.zip" -d "$TMP_DIR/xray-$abi"
  cp "$TMP_DIR/xray-$abi/xray" "$JNI_DIR/$abi/libxray.so"
  chmod +x "$JNI_DIR/$abi/libxray.so"

  echo ">> Mengunduh tun2socks untuk $abi"
  curl -L --fail -o "$JNI_DIR/$abi/libtun2socks.so" \
    "https://github.com/heiher/hev-socks5-tunnel/releases/download/${TUN2SOCKS_VERSION}/${T2S_ASSET[$abi]}"
  chmod +x "$JNI_DIR/$abi/libtun2socks.so"
done

rm -rf "$TMP_DIR"
echo ">> Selesai. Binary core siap dipaketkan ke APK."
