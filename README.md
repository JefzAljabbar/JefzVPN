# JefzVPN

Aplikasi Android client tunneling (Trojan / V2Ray / VLESS / VMess) berbasis Xray-core,
dibuat untuk dipakai dengan server milik sendiri. Fokus utama: performa jaringan
(latensi minimal, throughput maksimal) dan kemudahan pakai (tinggal paste link atau scan QR).

## Fitur
- Protokol: VMess, VLESS, Trojan
- Transport: WebSocket, TCP, gRPC, HTTPUpgrade — dengan/ tanpa TLS
- Import config: paste link (`vmess://`, `vless://`, `trojan://`), scan QR, atau isi manual
- Core native (Xray-core + hev-socks5-tunnel) untuk overhead serendah mungkin
- Build & release APK otomatis lewat GitHub Actions
- Update bisa dipasang tanpa uninstall (signing key konsisten antar rilis)

## Build sendiri
1. Push repo ini apa adanya — keystore rilis (`keystore/jefzvpn-release.keystore`)
   sudah disertakan di repo, jadi **tidak perlu setup secrets apa pun**. Keystore
   ini yang akan dipakai terus-menerus untuk menandatangani tiap rilis, sehingga
   update APK bisa dipasang tanpa uninstall.
2. Push ke branch `main`, atau jalankan workflow `Build & Release JefzVPN` manual
   (tab **Actions**) dan isi catatan rilis jika mau.
3. APK hasil build otomatis muncul di tab **Releases**, dan versi tercatat di bagian
   Changelog README ini.

> **Penting:** jaga repo ini tetap **private**. Karena keystore & passwordnya ikut
> di-commit demi kemudahan, siapa pun yang bisa melihat repo ini juga bisa
> menandatangani APK atas nama JefzVPN. Kalau nanti mau lebih aman, keystore ini
> bisa dipindah ke GitHub Secrets — tinggal bilang saja.

> Catatan: Xray-core dan hev-socks5-tunnel (keduanya pure Go) di-**compile langsung dari
> source** saat build CI (`scripts/build_core.sh`), bukan diunduh sebagai binary
> jadi — karena kedua proyek itu tidak merilis binary Android yang predictable
> namanya. Kalau mau pin ke versi tertentu, ubah `XRAY_TAG` / `TUN2SOCKS_TAG` di
> awal script tersebut.
>
> **Saat ini APK hanya dibuild untuk `arm64-v8a`** (HP keluaran 2017 ke atas,
> mayoritas device sekarang). Arsitektur lain (armeabi-v7a/x86) butuh Android NDK
> untuk cross-compile cgo — bisa ditambahkan belakangan kalau memang dibutuhkan,
> tinggal bilang saja.

## Struktur proyek
```
app/src/main/java/com/jefz/jefzvpn/
  core/   -> parsing link & builder config Xray (protokol-agnostic)
  vpn/    -> VpnService + pengelola proses native (CoreManager)
  data/   -> penyimpanan daftar server
  ui/     -> UI Compose
scripts/  -> dipakai CI: build core dari source (build_core.sh) & update README
```

## Changelog
- **v1.0.2** (2026-12-03) — Build otomatis dari commit 3ad17d9
- **v1.0.0** — Rilis awal (scaffold).
