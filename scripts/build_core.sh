#!/usr/bin/env bash
# Dijalankan oleh GitHub Actions (butuh Go toolchain + internet, lihat workflow).
#
# Xray-core dan tun2socks (xjasonlyu/tun2socks) sama-sama pure Go, sehingga bisa
# di-cross-compile langsung ke Android lewat "go build" biasa (CGO_ENABLED=0),
# TANPA perlu Android NDK atau gomobile. Ini lebih reliable dibanding mengunduh
# binary precompiled, karena kedua proyek itu tidak selalu merilis asset Android
# yang predictable namanya.
#
# Hasil: app/src/main/jniLibs/<abi>/libxray.so dan libtun2socks.so,
# otomatis ikut dipaketkan APK sebagai native lib (bisa dieksekusi tanpa root).
set -euo pipefail

# Default ke branch "main" (pasti ada) supaya build tidak gagal gara-gara nama tag
# release berubah. Kalau mau pin ke versi rilis tertentu, set env var ini saat
# memanggil script (atau override langsung di workflow build.yml).
XRAY_TAG="${XRAY_TAG:-main}"
TUN2SOCKS_TAG="${TUN2SOCKS_TAG:-main}"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JNI_DIR="$ROOT_DIR/app/src/main/jniLibs"
WORK_DIR="$(mktemp -d)"

# Go hanya mendukung cross-compile GOOS=android TANPA cgo untuk arch arm64.
# Untuk armeabi-v7a/x86/x86_64, Go butuh external (cgo) linking -> perlu Android NDK
# per-arch toolchain, yang jauh lebih kompleks & rapuh di CI. Karena hampir semua
# HP modern (2017+) sudah arm64-v8a, untuk sekarang kita build arch ini saja.
declare -A GOARCH_MAP=(
  [arm64-v8a]="arm64"
)

echo ">> Clone Xray-core @ $XRAY_TAG"
git clone --depth 1 --branch "$XRAY_TAG" https://github.com/XTLS/Xray-core.git "$WORK_DIR/xray-core"

echo ">> Clone tun2socks @ $TUN2SOCKS_TAG"
git clone --depth 1 --branch "$TUN2SOCKS_TAG" https://github.com/xjasonlyu/tun2socks.git "$WORK_DIR/tun2socks"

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

  echo ">> Build tun2socks untuk $abi (GOARCH=$arch)"
  (
    cd "$WORK_DIR/tun2socks"
    export GOOS=android GOARCH="$arch" CGO_ENABLED=0
    [ "$arch" = "arm" ] && export GOARM=7
    go build -o "$JNI_DIR/$abi/libtun2socks.so" -trimpath \
      -ldflags="-s -w" -v .
  )

  chmod +x "$JNI_DIR/$abi/libxray.so" "$JNI_DIR/$abi/libtun2socks.so"
done

rm -rf "$WORK_DIR"
echo ">> Selesai. Kedua binary core siap dipaketkan ke APK."
