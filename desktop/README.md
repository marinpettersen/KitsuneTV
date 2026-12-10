# KitsuneTV untuk Windows (Tauri)

Aplikasi desktop Windows: jendela Tauri (WebView2) yang membuka frontend web KitsuneTV, dengan backend Python
(FastAPI) ikut terbundel sebagai sidecar. Pengguna cukup memasang satu installer, tanpa Python dan tanpa server.

## Cara kerja

1. Tauri membuka jendela di halaman pembuka lokal (`desktop/splash/index.html`).
2. Aplikasi menjalankan `kitsune-backend.exe` (hasil PyInstaller `--onedir`) di `127.0.0.1`. Port 8767 dipakai bila
   kosong, jika tidak, port bebas lain.
3. Setelah `/api/ping` menjawab, halaman pembuka memindah jendela ke `http://127.0.0.1:<port>/`. Frontend dilayani
   backend lewat `KITSUNETV_FRONTEND_DIR` (atau `TATAP_FRONTEND_DIR` lama), jadi kode web tidak diubah.
4. Saat jendela ditutup, backend dimatikan lewat `/api/shutdown`, lalu dipaksa berhenti bila masih hidup.

Data pengguna (database, cache, log) ada di `%APPDATA%\app.kitsunetv.desktop\` (`anime.db`, `cache\`, `backend.log`).
Menghapus aplikasi tidak menghapus folder ini.

## Build installer lewat GitHub Actions

Workflow `.github/workflows/desktop.yml` jalan saat ada tag `v*` (bersamaan dengan `android.yml`) dan bisa dijalankan
manual (tab Actions, Run workflow) untuk uji. Hasilnya:

- `KitsuneTV_<versi>_x64-setup.exe` (NSIS, dipasang per pengguna, tanpa hak admin)
- `KitsuneTV_<versi>_x64_en-US.msi`

Untuk tag, keduanya dilampirkan ke GitHub Release berstatus draft. Untuk run manual, ambil dari Artifacts
(`KitsuneTV-Windows-Installer`). Tag harus sama dengan isi `VERSION` (mis. `v3.2.0` untuk `3.2.0`); workflow gagal bila beda.

Catatan: `android.yml` dan `desktop.yml` sama-sama membuat draft release untuk tag yang sama. Jika dua job selesai
nyaris bersamaan, GitHub kadang membuat dua draft. Bila itu terjadi, pindahkan aset ke satu draft dan hapus yang lain.

## Uji di laptop Windows (`D:\Project Iseng iseng\AnimeTV`)

Cara paling cepat: jalankan workflow manual, unduh artifact, pasang `.exe`.

Build lokal (butuh Python 3.11, Rust stable, Node 20, dan WebView2 yang sudah ada di Windows 10/11):

```powershell
cd "D:\Project Iseng iseng\AnimeTV"
python -m pip install -r requirements.txt pyinstaller
python tools\build_desktop_sidecar.py          # hasil: desktop\src-tauri\backend\
cd desktop
npx --yes @tauri-apps/cli@2 build               # hasil: desktop\src-tauri\target\release\bundle\
```

Untuk mencoba tanpa membuat installer: `npx --yes @tauri-apps/cli@2 dev` dari folder `desktop` (setelah sidecar dibuat).
Catatan: AGENTS.md melarang build desktop selama pengembangan fitur berjalan; build lokal ini hanya untuk uji
aplikasi desktop dan tidak menyentuh `dist/`.

Daftar periksa uji:

- Installer terpasang, ikon KitsuneTV muncul di Start Menu, jendela terbuka dan layar pembuka berpindah ke Beranda.
- Putar satu episode, coba layar penuh (F) dan keluar dengan Esc.
- Tutup jendela lalu cek Task Manager: tidak ada `kitsune-backend.exe` tersisa.
- Buka lagi: riwayat tontonan dan tema tetap ada.
- Jalankan dua kali berurutan: instance kedua memakai port lain dan tetap jalan.

## Code signing dan peringatan Windows

Installer belum ditandatangani, jadi:

- **SmartScreen** ("Windows protected your PC") pasti muncul. Pengguna klik "More info", lalu "Run anyway". Hilang
  hanya jika installer ditandatangani sertifikat code signing (OV/EV, atau Azure Trusted Signing).
- **Defender**: sidecar dibuat dengan `--onedir` dan tanpa UPX untuk mengurangi false positive PyInstaller. Bila
  tetap terblokir, laporkan file ke Microsoft (https://www.microsoft.com/wdsi/filesubmission).
- **Smart App Control** (Windows 11 yang masih baru, mode aktif): bisa memblokir aplikasi tanpa tanda tangan sepenuhnya,
  tanpa tombol "Run anyway". Jarang aktif, tetapi tidak bisa dilewati tanpa signing.

## Batasan

- Hanya Windows x64. Tidak ada auto-update (pembaruan: pasang installer versi baru di atasnya).
- Fitur pemutar eksternal (MPV) dan launcher mini dari `launcher/` (Go) tidak ada di versi Tauri.
- Ukuran installer sekitar 50 sampai 60 MB karena Python dan pustaka ikut terbundel.
