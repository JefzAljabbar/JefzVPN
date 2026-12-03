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
1. Siapkan keystore rilis, lalu simpan sebagai GitHub Secrets di repo ini:
   - `JEFZVPN_KEYSTORE_BASE64` (hasil `base64 -w0 keystore.jks`)
   - `JEFZVPN_KEYSTORE_PASSWORD`
   - `JEFZVPN_KEY_ALIAS`
   - `JEFZVPN_KEY_PASSWORD`
2. Push ke branch `main`, atau jalankan workflow `Build & Release JefzVPN` manual
   (tab **Actions**) dan isi catatan rilis jika mau.
3. APK hasil build otomatis muncul di tab **Releases**, dan versi tercatat di bagian
   Changelog README ini.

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
