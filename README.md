<div align="center">
  <img src="frontend/assets/icon-512.png" width="112" height="112" alt="KitsuneTV Logo">
  <h1>KitsuneTV</h1>
  <p>Aplikasi pemutar anime mandiri multiplatform (Android TV, Android HP, Windows, Linux, Web) dengan backend lokal dan data yang disimpan di perangkat sendiri.</p>
  <p><sub>Fork dari <a href="https://github.com/Cerminsiji/tatap">Tatap</a> karya Cerminsiji, dikembangkan ulang dengan desain dan fitur baru.</sub></p>

  <p>
    <a href="https://github.com/marinpettersen/KitsuneTV/releases/latest"><img src="https://img.shields.io/github/v/release/marinpettersen/KitsuneTV?style=flat-square&color=E8A25C&label=Rilis" alt="Release"></a>
    <a href="https://github.com/marinpettersen/KitsuneTV/releases"><img src="https://img.shields.io/github/downloads/marinpettersen/KitsuneTV/total?style=flat-square&color=3fb950&label=Unduhan" alt="Unduhan"></a>
    <a href="https://github.com/marinpettersen/KitsuneTV/stargazers"><img src="https://img.shields.io/github/stars/marinpettersen/KitsuneTV?style=flat-square&logo=github&color=e3b341&label=Stars" alt="Stars"></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/Lisensi-GPL--3.0-blue.svg?style=flat-square" alt="License"></a>
  </p>

  <p>
    <a href="https://github.com/marinpettersen/KitsuneTV/releases/latest/download/kitsune-release-v2.12.8.apk"><img src="https://img.shields.io/badge/Download-Android%20Mobile-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android Mobile APK"></a>
    <a href="https://github.com/marinpettersen/KitsuneTV/releases/latest/download/kitsune-tv-release-v2.12.8.apk"><img src="https://img.shields.io/badge/Download-Android%20TV-0081C9?style=for-the-badge&logo=android&logoColor=white" alt="Android TV APK"></a>
    <a href="https://github.com/marinpettersen/KitsuneTV/releases/latest/download/kitsune-windows-x64-portable.zip"><img src="https://img.shields.io/badge/Download-Windows%20x64-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Windows Portable"></a>
    <a href="https://github.com/marinpettersen/KitsuneTV/releases/latest/download/Kitsune-x86_64.AppImage"><img src="https://img.shields.io/badge/Download-Linux%20AppImage-FCC624?style=for-the-badge&logo=linux&logoColor=black" alt="Linux AppImage"></a>
  </p>
</div>

---

## Fitur Utama

- **Tampilan TV untuk remote:** menu atas (Beranda, Jadwal, Jelajah, Koleksi), beranda dengan hero dan baris kartu (Modern / Grid / Klasik), halaman detail besar, serta tema Gelap / Terang / AMOLED dengan pilihan warna aksen.
- **Pemutar TV:** panel pengaturan di sisi kanan (kualitas, kecepatan, subtitle, gaya, sinkron), penanda opening/ending di seek bar, kartu "Berikutnya" dengan hitung mundur, dan layar jeda.
- **Beberapa sumber stream:** HiAnime, Otakudesu, AniChan, dan ani.pm sebagai cadangan terakhir, dengan DNS-over-HTTPS dan penanganan koneksi TLS agar pemutaran lebih stabil.
- **Lewati opening & ending (AniSkip):** sekali tekan di remote TV (`OK` / `>>`) atau keyboard (`S`).
- **Lanjutkan menonton:** posisi tontonan tersimpan per episode, badge "Ep N baru" bila episode berikutnya sudah tayang, dan tandai episode sudah/belum ditonton.
- **Sinkron antar perangkat (opsional):** riwayat, progres, dan favorit bisa disamakan di TV, HP, dan laptop memakai kode sinkron, tanpa akun.
- **Atur dari HP:** API key AI dan URL subtitle bisa dikirim dari HP ke TV lewat kode QR.
- **Rekomendasi & trailer:** baris "Mirip dengan ini" dan tombol Trailer di halaman detail.

---

## Takarir (Subtitle)

KitsuneTV menyediakan opsi takarir yang dapat dipilih langsung dari pemutar:

| Opsi Takarir | Pilihan di Pemutar | Keterangan |
| :--- | :--- | :--- |
| **Smart Fansub & Merge** | `Bahasa Indonesia` | Menggabungkan takarir komunitas (AnimeTosho & OpenSubtitles) dan takarir bawaan dengan penyesuaian istilah populer anime. |
| **AI Fansub (BYOK)** | `Bahasa Indonesia (AI)` | Opsi terjemahan menggunakan model bahasa dengan kunci API pribadi pengguna (Gemini, Groq, OpenAI, Ollama). |
| **Track Bawaan (Softsub)** | `English` / Bahasa Asli | Takarir bawaan resmi dari penyedia stream dalam format WebVTT/ASS. |
| **Sumber Sub Indo** | `Otakudesu` | Pilihan beralih ke penyedia dengan takarir Bahasa Indonesia langsung. |

### Konfigurasi AI Fansub (BYOK)

Untuk menggunakan terjemahan gaya fansub berbasis LLM (BYOK), Anda dapat memasukkan API key langsung via modal pengaturan AI (`⚙️ AI`) di pemutar video atau melalui perintah cepat pada kolom pencarian / terminal in-app:

| Perintah | Layanan / Provider | Model Free Tier Default & Pilihan |
| :--- | :--- | :--- |
| `:gemini <api_key>` | Google AI Studio | `gemini-3.1-flash-lite` *(Default)*, `gemini-3.5-flash`, `gemini-3.5-flash-lite` |
| `:groq <api_key>` | Groq Cloud | `llama-3.3-70b-versatile` *(Default)*, `llama-3.1-8b-instant`, `gemma2-9b-it` |
| `:openrouter <api_key>` | OpenRouter (Free) | `google/gemini-2.0-flash-exp:free` *(Default)*, `meta-llama/llama-3.3-70b:free`, `deepseek/deepseek-r1:free` |
| `:cerebras <api_key>` | Cerebras (Fast Free) | `llama3.3-70b` *(Default / 2000+ t/s)*, `llama3.1-8b` |
| `:openai <api_key>` | OpenAI | `gpt-4o-mini` |

> [!TIP]
> **Model mengikuti API key:** Dialog pengaturan AI Fansub membaca daftar model langsung dari provider memakai key Anda, lalu menampilkan model gratis yang tersedia sebagai chip. Klik salah satu untuk berganti model. Di TV, key bisa ditempel dari HP lewat QR (**Tempel dari HP**).

Perintah manajemen: `:apikey` (cek status kunci & rekomendasi model), `:apikey clear` (hapus kunci), `:model <nama_model>` (ganti model manual), `:prompt` (atur persona/gaya bahasa fansub).

---

## Unduh dan Instalasi

Pilih paket instalasi resmi sesuai perangkat Anda:

| Platform Perangkat | Tombol Unduh Langsung | Format Berkas | Keterangan & Kompatibilitas |
| :--- | :---: | :---: | :--- |
| **Android Ponsel / Tablet** | [![Unduh Android APK](https://img.shields.io/badge/Download-Android%20APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/marinpettersen/KitsuneTV/releases/latest/download/kitsune-release-v2.12.8.apk) | `.apk` (~35 MB) | Signed Production APK (Android 7.0 s/d 16, Watch Portrait View & Adaptive Icons) |
| **Android TV / Google TV** | [![Unduh Android TV APK](https://img.shields.io/badge/Download-Android%20TV%20APK-0081C9?style=for-the-badge&logo=android&logoColor=white)](https://github.com/marinpettersen/KitsuneTV/releases/latest/download/kitsune-tv-release-v2.12.8.apk) | `.apk` (~35 MB) | Signed Production APK khusus TV (Leanback 10-foot UI & Remote D-pad) |
| **Windows (x64)** | [![Unduh Windows Portable](https://img.shields.io/badge/Download-Windows%20Portable-0078D6?style=for-the-badge&logo=windows&logoColor=white)](https://github.com/marinpettersen/KitsuneTV/releases/latest/download/kitsune-windows-x64-portable.zip) | `.zip` (~26 MB) | Standalone Portable (Ekstrak zip & jalankan `Kitsune.exe`) |
| **Linux (x86_64)** | [![Unduh Linux AppImage](https://img.shields.io/badge/Download-Linux%20AppImage-FCC624?style=for-the-badge&logo=linux&logoColor=black)](https://github.com/marinpettersen/KitsuneTV/releases/latest/download/Kitsune-x86_64.AppImage) | `.AppImage` (~58 MB) | Standalone AppImage (Berikan izin `chmod +x` lalu jalankan) |

> [!TIP]
> **Mengalami Kendala Pemasangan pada Android (Samsung One UI, Xiaomi/HyperOS, dll.)?**  
> Jika ponsel Anda (khususnya Samsung One UI 6.0+) memblokir pemasangan dengan pesan *"Pemasangan diblokir (Auto Blocker)"* atau *"Diblokir oleh Play Protect"*, ikuti solusi langkah-demi-langkah pada **[Panduan Pemecahan Masalah Instalasi Android](docs/TROUBLESHOOTING_ANDROID.md)**.

Seluruh versi rilis sebelumnya tersedia di [halaman rilis GitHub](https://github.com/marinpettersen/KitsuneTV/releases). Kedua APK ditandatangani dengan kunci rilis KitsuneTV (skema v1 + v2).

### Pindah dari Tatap atau KitsuneTV versi lama

Mulai rilis setelah v2.12.8, ID aplikasi Android berubah dari `id.tatap.app` menjadi **`id.kitsunetv.app`** (TV: `id.kitsunetv.app.tv`), supaya tidak bentrok dengan aplikasi Tatap asli. Android menganggapnya aplikasi baru, jadi versi lama tidak tertimpa dan datanya tidak ikut pindah otomatis. Cara pindah:

1. Di aplikasi lama, buka **Menu → Sinkron**, nyalakan sinkron, lalu catat kodenya. Nyalakan juga **Ikut sinkronkan pengaturan AI** bila ingin API key ikut pindah.
2. Pasang KitsuneTV versi baru, buka **Menu → Sinkron**, lalu masukkan kode yang sama. Riwayat, progres tonton, dan favorit akan ditarik kembali.
3. Setelah data muncul, hapus aplikasi lama.

Nama berkas rilis juga berubah dari `tatap-*` menjadi `kitsune-*` sejak v2.12.8, sehingga pembaruan dari aplikasi versi lama perlu dipasang manual sekali dari halaman rilis.

### Panduan Penggunaan Windows (Portable x64)

Paket **Windows Portable** adalah aplikasi desktop mandiri (*standalone*) tanpa proses instalasi yang rumit:

1. **Unduh & Ekstrak:**
   - Unduh berkas **`kitsune-windows-x64-portable.zip`** dari tabel di atas.
   - Ekstrak seluruh isi berkas zip ke folder mana pun di PC Anda (misalnya `D:\KitsuneTV` atau flashdisk portabel).
2. **Jalankan Aplikasi Langsung:**
   - Masuk ke folder hasil ekstrak dan klik dua kali pada **`Kitsune.exe`** (versi sebelum 3.0.0: `Tatap.exe`).
   - Aplikasi akan langsung menampilkan layar *Bootscreen Splash* responsif sembari menginisialisasi backend lokal (`127.0.0.1:8767`) dan membuka jendela aplikasi desktop berbasis Microsoft Edge WebView2 dengan akselerasi GPU zero-copy.
   - *Tidak membutuhkan instalasi Python, Node.js, maupun dependensi eksternal lainnya.*
3. **Mode Pinned Always-On-Top Mini Player (Multitasking Sambil Nonton):**
   - Saat anime sedang diputar, tekan tombol keyboard **`i`** atau klik tombol **`📌 PIN`** pada bilah kendali pemutar.
   - Jendela aplikasi akan otomatis mengecil ke sudut layar (560×315 piksel) dan terkunci selalu di lapisan teratas (*Always-on-Top* via Win32 `HWND_TOPMOST`), sehingga Anda dapat mengetik, bekerja, atau browsing tanpa tertutup jendela lain.
   - Seluruh kontrol bawah otomatis bersembunyi untuk memberikan ruang pandang yang bersih bebas distraksi, sementara **subtitle Bahasa Indonesia tetap dirender utuh dan tajam** di atas video.
   - Untuk mengembalikan jendela ke ukuran semula, tekan kembali tombol **`i`**, tombol **`Kembalikan`** di bilah atas pemutar, atau tombol **`Esc`**.
4. **Pintasan Keyboard (Hotkeys) Lengkap di Windows:**
   - `Spasi` / `K` : Putar / Jeda video (*Play / Pause*)
   - `F` : Masuk / Keluar mode layar penuh (*Fullscreen*)
   - `i` : Toggle Pinned Mini Player Always-on-Top
   - `←` / `→` : Mundur / Maju 5 detik (*Scrubbing*)
   - `J` / `L` : Mundur / Maju 10 detik
   - `[` / `]` : Navigasi grup rentang episode atau atur kecepatan putar
   - `N` / `P` : Lompat ke Episode Berikutnya / Sebelumnya
   - `S` : Lewati Opening/Ending otomatis (AniSkip)
   - `M` : Matikan / Nyalakan audio (*Mute toggle*)
   - `/` : Buka terminal perintah in-app & pencarian cepat
   - `Esc` : Keluar dari Fullscreen, tutup Mini Player, atau batalkan dialog

---

### Menjalankan Versi Self-Hosted (Web Server / VPS / Localhost)

Bagi pengguna yang ingin menjalankan KitsuneTV sebagai layanan web mandiri (*self-hosted*) di server lokal, HomeLab, maupun VPS Linux:

1. **Prasyarat Sistem:**
   - Python 3.11 atau lebih baru (`python3 --version`)
   - Git (`git --version`)

2. **Kloning & Pemasangan Otomatis:**
   ```bash
   git clone https://github.com/marinpettersen/KitsuneTV.git
   cd KitsuneTV
   ./install.sh
   ```
   *Skrip `./install.sh` akan menyiapkan virtual environment Python (`venv/`), memasang seluruh pustaka dependensi (`requirements.txt`), serta menginisialisasi basis data SQLite lokal.*

3. **Menjalankan Layanan:**
   - **Mode Interaktif (Foreground):**
     ```bash
     ./run.sh
     ```
     Buka peramban di `http://127.0.0.1:8767`.
   - **Mode Latar Belakang (Background Daemon Service):**
     ```bash
     ./manage.sh start     # Menjalankan server di latar belakang
     ./manage.sh status    # Memeriksa status proses dan PID
     ./manage.sh logs      # Melihat log aktivitas pemutaran & server
     ./manage.sh stop      # Menghentikan server
     ```

4. **Akses Jaringan Lokal (LAN) atau Server VPS (Remote Access):**
   Secara bawaan, backend mendengarkan pada host lokal `127.0.0.1`. Untuk membuka akses ke perangkat lain dalam satu jaringan Wi-Fi/LAN atau server publik, setel variabel `APP_HOST` ke `0.0.0.0`:
   ```bash
   APP_HOST=0.0.0.0 ./run.sh
   ```
   *Atau buat berkas konfigurasi `.env` pada direktori root:*
   ```env
   APP_HOST=0.0.0.0
   APP_PORT=8767
   ```
   Akses antarmuka web dari perangkat apa pun di peramban via `http://<IP_SERVER_ANDA>:8767`.

---

## Panduan Navigasi & Kontrol

### 1. Desktop & Web (Keyboard)

#### Pemutar Video (Player)
| Tombol | Fungsi |
| :--- | :--- |
| `Spasi` | Putar / Jeda pemutaran video |
| `F` | Masuk / Keluar mode layar penuh (*Fullscreen*) |
| `←` / `→` | Mundur / Maju 5 detik (*Seek*) |
| `[` / `]` | Perlambat / Percepat kecepatan putar (`0.5x` s/d `2.0x`) |
| `S` | Lewati opening/ending (jika terdeteksi) atau beralih sumber stream |
| `N` / `P` | Pindah langsung ke episode berikutnya / sebelumnya |
| `M` | Matikan / Nyalakan audio (*Mute toggle*) |
| `Esc` | Keluar mode layar penuh atau menutup pemutar video |

#### Antarmuka Beranda & Dialog
| Tombol | Fungsi |
| :--- | :--- |
| `/` atau `⌘K` / `Ctrl+K` | Membuka command palette: cari anime atau jalankan perintah (awali `:` untuk perintah saja) |
| `1`–`6` | Pindah cepat ke Musim ini, Masih tayang, Jadwal, Riwayat, Favorit, atau Katalog |
| `↑` / `↓` | Navigasi riwayat perintah terminal atau pemilihan kartu anime |
| `[` / `]` | Berpindah halaman katalog atau berganti hari pada tab jadwal |
| `Enter` | Menjalankan pencarian atau mengonfirmasi pilihan dialog aktif |
| `Esc` | Membatalkan dialog riwayat tontonan atau menutup modal informasi |

---

### 2. Android TV (Remote D-Pad 10-Foot UI)

Antarmuka Android TV dirancang khusus untuk pengoperasian penuh via remote kontrol D-pad:

| Tombol Remote | Fungsi di Layar Utama & Katalog | Fungsi Saat Pemutaran Video (Player) |
| :--- | :--- | :--- |
| `D-Pad Kiri / Kanan` | Berpindah antar kartu anime atau chip hari | Mundur / Maju 5 detik (*Seek*) |
| `D-Pad Atas` | Dari tepi atas konten kembali ke menu atas (Beranda, Jadwal, Jelajah, Koleksi, Cari, Menu) | Menampilkan kontrol pemutar |
| `D-Pad Bawah` | Menjelajahi baris konten anime di bawahnya | Memfokuskan tombol *Lewati Opening/Ending* jika aktif, atau menyembunyikan kontrol |
| `D-Pad Tengah / OK` | Membuka detail anime atau konfirmasi pilihan. **Tahan OK** pada kartu Lanjutkan menonton atau ubin episode untuk menu tambahan (tandai ditonton, putar dari awal, hapus) | Putar / Jeda; mengeksekusi *Lewati Opening/Ending* saat tombol skip terfokus; konfirmasi *Lanjutkan* pada dialog riwayat |
| `>>` *(Fast-Forward)* | – | Melompati opening/ending secara langsung tanpa memindahkan fokus remote |
| `<<` *(Rewind)* | – | Mundur 10 detik |
| `Next / Previous` | – | Pindah ke episode berikutnya / sebelumnya |
| `Menu / Info / Settings` | Membuka Menu (tema, tampilan beranda, sumber streaming, pengaturan AI, sinkron, cek pembaruan) | Membuka panel Pengaturan pemutar (kualitas, kecepatan, subtitle, gaya, sinkron, rasio, lewati OP/ED) |
| `Kembali / Back` | Kembali ke menu sebelumnya atau tutup dialog | Menyembunyikan bar kontrol pemutar / kembali ke detail anime |

---

### 3. Android Ponsel & Tablet (Gesture Layar Sentuh)

| Gesture / Sentuhan | Area Layar | Fungsi |
| :--- | :--- | :--- |
| Geser Vertikal Sisi Kanan | Layar kanan pemutar | Mengatur volume suara secara halus (*continuous*) |
| Geser Vertikal Sisi Kiri | Layar kiri pemutar | Mengatur tingkat kecerahan layar (*brightness*) |
| Ketuk Dua Kali (*Double Tap*) | Layar kiri / kanan | Mundur / Maju 10 detik |
| Tombol Rasio Aspek | Bar kontrol atas | Beralih mode tampilan rasio (*Fit, Fill, Zoom, Stretch*) |

---

## Kredit

KitsuneTV adalah fork dari **[Tatap](https://github.com/Cerminsiji/tatap)** karya Cerminsiji. Seluruh fondasi aplikasi (backend, scraper, mesin subtitle, dan aplikasi Android) berasal dari proyek tersebut. Bila ingin mendukung pembuat aslinya:

<p align="left">
  <a href="https://trakteer.id/bagus_azizul" target="_blank">
    <img src="https://img.shields.io/badge/Trakteer-Dukung%20Karya-be1e2d?style=for-the-badge" height="38" alt="Dukung di Trakteer">
  </a>
  &nbsp;
  <a href="https://ko-fi.com/L5J028GNTA" target="_blank">
    <img src="https://img.shields.io/badge/Ko--fi-Beli%20Kopi-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white" height="38" alt="Support di Ko-fi">
  </a>
</p>

---

## Catatan Layanan & Lisensi

- Memerlukan koneksi internet aktif untuk mengambil metadata anime dan memutar stream video.
- Aplikasi bertindak sebagai agregator konten publik dan tidak menyimpan berkas video pada server tersendiri.
- Catatan riwayat perubahan versi terdokumentasi di [CHANGELOG.md](CHANGELOG.md) mengikuti kaidah [Semantic Versioning 2.0.0](https://semver.org/lang/id/).
- Lisensi di bawah [GPL-3.0](LICENSE), mengikuti proyek asal Tatap.
