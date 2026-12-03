# JefzVPN

Aplikasi Android client tunneling (Trojan / V2Ray / VLESS / VMess) berbasis Xray-core,
dibuat untuk dipakai dengan server milik sendiri. Fokus utama: performa jaringan
(latensi minimal, throughput maksimal) dan kemudahan pakai (tinggal paste link atau scan QR).

## Fitur
- Protokol: VMess, VLESS, Trojan
- Transport: WebSocket, TCP, gRPC, HTTPUpgrade — dengan/ tanpa TLS
- Import config: paste link (`vmess://`, `vless://`, `trojan://`), scan QR, atau isi manual
- Core native (Xray-core + tun2socks) untuk overhead serendah mungkin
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

> Catatan: workflow mengunduh binary resmi Xray-core dan tun2socks saat build
> (`scripts/download_core.sh`). Cek nama/versi asset di sana sebelum build pertama,
> karena nama file rilis upstream bisa berubah dari waktu ke waktu.

## Struktur proyek
```
app/src/main/java/com/jefz/jefzvpn/
  core/   -> parsing link & builder config Xray (protokol-agnostic)
  vpn/    -> VpnService + pengelola proses native (CoreManager)
  data/   -> penyimpanan daftar server
  ui/     -> UI Compose
scripts/  -> dipakai CI: unduh core & update README
```

## Changelog
- **v1.0.0** — Rilis awal (scaffold).
