# Rencana redesign UI Android TV + mode terang

Acuan: Figma `KitsuneTV` (fileKey `Dqq4fhv6q0l5Zssg8VhJ2P`), halaman Screens `0:1`, dan `docs/figma-ui-brief.md`.
Status (diperbarui 2026-12-19): **redesign sudah diimplementasikan di web, desktop, TV, HP, dan tablet.** Web mengikuti frame Figma sejak 2.12.8 (termasuk mode terang), dan desktop memakai frontend web yang sama lewat launcher Windows portable, AppImage, dan aplikasi Tauri. TV menyelesaikan langkah 1–4 (tema Gelap/Terang/AMOLED, menu atas, Beranda Modern/Klasik, Jelajah, Detail, Menu bergrup, sheet pemutar, bar bawah player, kartu Berikutnya; lihat `CHANGELOG.md` 2.12.8); Beranda Grid gaya bento sudah dibuat (keputusan 4); sisa TV: verifikasi tangkapan layar per layar (langkah 5). HP mengikuti frame "Phone" sejak 3.1.0, dan sisa "Belum ikut" (dialog pembaruan, player landscape, segmen Koleksi "Ditonton") selesai di [Unreleased]. Tablet mengikuti frame "Tablet" sejak [Unreleased] (`TabletUi.java`, `activity_main_tablet.xml`, `activity_detail_tablet.xml`); kontrol bawah pemutar dan panel gaya subtitle tablet belum. Bagian 1–3 di bawah adalah pemetaan awal sebelum implementasi.

## 1. Cara warna dan tema diterapkan sekarang

| Lapisan | Mekanisme | Ikut tema? |
|---|---|---|
| Latar / surface / elevated / border / aksen | Atribut tema `?attr/kit*` di `values/themes.xml` (`Theme.KitsuneTV`, `Theme.KitsuneTV.Amoled`, overlay `Accent.*`), dipakai lewat `res/color/*.xml` (30 color state list), diterapkan oleh `Palette.apply()` sebelum `setContentView` di Main/Detail/Player | Ya |
| Latar transparan untuk gradien | `kitBgA00/66/80/C8/F0` (gradien tidak bisa membaca CSL ber-`?attr`) | Ya |
| **Warna teks** | `values/colors.xml`: `text_primary/secondary/muted/dim/hint/success/warning/danger` berupa hex tetap. Dipakai ±250 kali di layout | **Tidak**. Ini penghalang utama mode terang |
| Hex langsung di XML | 298 kemunculan di layout/drawable, terbanyak di `dialog_catalog_filter`, `dialog_ai_settings`, `activity_player`, `activity_main`, `activity_detail_tv`, `item_episode_tv` (`#FF9C9890`), dan drawable chip/scrim | Tidak |
| Hex dari Java | ±100 di `MainActivity` (30), `DetailActivity` (25), `PlayerActivity` (21), `AnimeAdapter` (11), `TvFocusHelper` (4). Kebanyakan teks (`0xFFF2F0EC`, `0xFF8E8B86`) dan putih | Tidak (kecuali yang lewat field `Palette.*`) |
| Ganti tema | Pref `pref_amoled` dan `pref_accent`, lalu `recreate()` | Butuh `recreate()` |

**Kesimpulan:** fondasinya (attr tema + `Palette`) sudah benar. Yang kurang adalah teks, hex yang tersebar, dan drawable. Mode terang = satu style tema `Theme.KitsuneTV.Light` ditambah atribut teks baru, lalu semua hex dialihkan ke atribut. Ganti tema tetap memakai `recreate()` (layar dibangun ulang ±0,3 detik). Tanpa restart penuh, aplikasi tidak perlu ditutup.

## 2. Daftar selisih per layar (desain vs app sekarang)

Catatan: selisih di bawah ini dari pembacaan kode dan pengamatan app di sesi sebelumnya. Perangkat TV tidak terjangkau dari kantor, jadi screenshot "sebelum" belum diambil. Itu dilakukan di awal implementasi.

### Semua layar
- **Token:** gelap sudah sesuai. Terang dan teks bertema belum ada. Aksen terang `#D0822F` per aksen perlu varian "terang" (6 aksen × 2).
- **Fokus:** sekarang skala ±1.05 plus bingkai. Desain: bingkai aksen 2dp + skala 1.05–1.08, tanpa glow. Perlu dicek di `TvFocusHelper` dan drawable fokus (ada `accent_cyan_glow`).
- **Tipografi:** desain memakai Inter + mono untuk angka (badge `Ep 9`, jam `21:30 WIB`, `7 judul`, keycap). App memakai sans-serif sistem dan monospace sistem. Usul: tetap font sistem (Roboto mirip Inter), dan pakai monospace untuk angka, tanpa menambah file font. Kalau mau Inter persis, tambah ±300 KB font.

### Beranda Modern (`10:5735`, `10:5989`)
- Bar atas sudah ada (56dp). Selisih: tab aktif berupa pil berlatar aksen-transparan (sekarang pil surface), status "● lokal" dengan titik hijau, tombol Menu berbingkai dengan ikon, dan keycap `/` di kotak cari.
- Hero: chip info dengan bingkai garis (sekarang latar terisi), badge "Ep 3 baru" hijau di kicker, indikator halaman hero (titik) di kanan bawah, tombol Tonton aksen solid.
- Baris: header "Lanjutkan menonton" + jumlah kanan (`7 judul`, mono). Kartu "Tayang hari ini" memakai ikon jam + jam tayang mono dan badge "Baru" hijau di kanan atas poster.

### Beranda Grid (`10:6525`) — perubahan terbesar
- **Sekarang:** hero + kisi poster vertikal per kategori.
- **Desain:** bento. Kartu sorotan besar (±470×264) di kiri, 4 kartu lanskap (±214×120) berisi judul dan jam di atas gambar, lalu baris "Lanjutkan menonton" berupa kartu lanskap (±214×120) dengan "Ep 9 · sisa 09:12" dan garis progres. Butuh gambar lanskap (banner AniList; untuk judul tanpa banner pakai cover yang di-crop).

### Beranda Klasik + Sidebar (`10:6868`)
- Sidebar sudah ada (210dp). Selisih: ikon garis per item (Beranda/Jadwal/Jelajah/Koleksi/Cari), item aktif berupa pil, Menu di bawah, dan status "● backend lokal · 12 ms" di dasar sidebar.
- Kartu: judul + "sisa 09:12" (mono) di bawah poster.

### Jelajah (`10:7096`)
- Chip filter dengan ikon dan panah dropdown (Musim ini / Genre / Tahun / Filter katalog), info kanan "248 judul · urut populer".
- Kartu: judul + "★ 8.7 · TV · 10 eps" (mono).
- Paginasi berbentuk pil mengambang di tengah bawah (‹ 1 2 3 … 21 ›), plus petunjuk keycap "OK Detail · D-pad Pilih" kiri bawah dan "Halaman 1 / 21" kanan bawah.

### Detail (`10:7587`, `10:7853`)
- Layout atas mirip yang sekarang (poster kiri, banner kanan memudar). Selisih: petunjuk keycap "Back Kembali" kiri atas, chip info bergaris, tombol "Lanjutkan · Ep 58" aksen solid plus Favorit/Trailer berlatar surface, label kecil "Musim" dan "Episode" di atas chip, dan progres "57 / 170 ditonton" dengan bar di kanan.
- **Kotak episode baru:** ditonton = redup + ✓ kecil di pojok, sedang ditonton = garis progres aksen di bawah, fokus = bingkai aksen, angka mono di tengah.
- Saat fokus turun ke kisi: header ringkas (thumbnail kecil + judul + "Serial TV · Studio Pierrot"), legenda (✓ Ditonton, ▬ Sedang ditonton, ● Episode baru), dan kisi 10×5 penuh, lalu "Mirip dengan ini" di bawah. Sekarang halaman hanya digeser, tanpa header ringkas dan legenda.

### Player (`10:8182`, `10:8296`)
- Bar atas: judul + "Ep 4 · SUB · 1080p · HiAnime" (mono), jam di kanan.
- Seek bar dengan penanda segmen OP/ED dan label kecil "OP"/"ED". Waktu kiri/kanan mono.
- Baris bawah: "Episode 4 dari 10" kiri, kontrol tengah (⏮ ↺ ⏸ ↻ ⏭, tombol play dalam lingkaran), kanan berupa pil "1080p", "1.0×", "ID" dan ikon pengaturan.
- Subtitle: kotak gelap per baris.
- Tombol "Lewati Opening" pil bergaris aksen.
- Kartu Berikutnya: thumbnail, "Berikutnya / Episode 5 / Frieren Season 2 · 24 mnt / Diputar dalam 7 d", bar hitung mundur, dan tombol Putar sekarang/Batal, plus petunjuk keycap di atasnya. Sekarang kartunya lebih sederhana tanpa thumbnail.
- Player tetap gelap di tema terang.

### Sheet pengaturan pemutar (`10:8334`, terang `15:24475`)
- **Sekarang:** `AlertDialog` daftar teks biasa ("Pilihan Kualitas Video (BEST)" …).
- **Desain:** panel kanan (±380dp) bergaya sheet: judul + "Ep 4 · SUB · HiAnime", baris berikon dengan nilai kanan (mono) dan chevron, pemisah, toggle "Putar via ani.pm" dengan keterangan, dan keycap "OK Ubah · Back Tutup". Perlu layout dialog kustom, bukan `AlertDialog.setItems`.
- Catatan: di desain "Putar via ani.pm" berupa **toggle** (cadangan otomatis), sedangkan di app sekarang berupa aksi "putar sekarang". Usul: toggle = pilihan sumber ani.pm (sama dengan Menu → Sumber), dan tetap ada aksi untuk pindah sekarang. Perlu keputusan.

### Menu dialog (`10:8440`, terang `15:24496`)
- **Sekarang:** daftar perintah ala terminal (`:source`, badge) dalam `dialog_command_help.xml`.
- **Desain:** dialog 600dp terpusat, judul "Menu" + "KitsuneTV 2.12.8", grup Tampilan / Sumber streaming / Lainnya, baris berikon dengan nilai kanan (pil mono), toggle AMOLED, titik warna aksen, dan "Urutan sumber" berupa rantai pil HiAnime → Otakudesu → AniChan → ani.pm. Item lain yang sekarang ada di menu (Filter, Genre, Musim, Ping, Riwayat, AI, dll.) tidak semua tampil di desain. Perlu keputusan: pindah ke grup "Lainnya" atau tetap ada di bawah.
- Tambahan untuk mode terang: baris **Tema: Gelap / Terang / AMOLED** menggantikan toggle AMOLED.

## 3. Rencana implementasi (branch baru `feat/tv-redesign` dari `fix/tv-stability`)

1. **Token dan tema (fondasi).**
   - Tambah attr teks `kitText/kitTextSecondary/kitTextMuted/kitTextHint/kitSuccess/kitDanger/kitOnAccent`, lalu ubah `@color/text_*` menjadi CSL ber-`?attr`. Nama resource tetap, jadi ±250 pemakaian di layout otomatis ikut.
   - Tambah `Theme.KitsuneTV.Light` dan varian aksen terang (`Accent.*.Light`).
   - `Palette`: pref `pref_theme` = gelap/terang/amoled (migrasi dari `pref_amoled`), field teks untuk Java, plus helper `Palette.onImage*()` yang selalu gelap untuk teks/scrim di atas gambar.
   - `PlayerActivity` dipaksa gelap, kecuali sheet di atasnya.
2. **Bersihkan hex.** Hex di layout/drawable dan Java TV dialihkan ke token (sekitar 400 tempat). Dikerjakan per file dengan skrip yang mencocokkan nilai ke token terdekat, lalu dicek manual. Ilustrasi (`ic_anime_mascot_empty`, logo) tidak diubah.
3. **Mode terang menyala dulu** di layar yang ada sekarang, sebelum perubahan tata letak, supaya regresi mudah dilacak.
4. **Tata letak per layar**, urutan dari yang paling sering dilihat: Beranda Modern → Detail + kotak episode → Menu dialog → sheet pengaturan pemutar → Player (kontrol + kartu Berikutnya) → Jelajah → Klasik/Sidebar → Grid bento (paling besar, terakhir).
5. **Verifikasi:** build debug APK, screenshot tiap layar di MiTV (`adb exec-out screencap`, 1920×1080) dibandingkan dengan screenshot Figma, di Gelap/Terang/AMOLED, dan cek jank dengan `gfxinfo`. Selisih yang tersisa dicatat di dokumen ini.

**Perkiraan ukuran:** besar (langkah 1–3 ±1 sesi, langkah 4 ±2–3 sesi). Pengujian perangkat hanya bisa dilakukan saat di rumah (TV tidak terjangkau dari kantor). Build debug dan kompilasi bisa jalan dari kantor.

## 4. Keputusan yang dibutuhkan

1. **Font:** tetap font sistem + monospace sistem (usulan), atau tambahkan Inter + JetBrains Mono (±300–400 KB)?
2. **"Putar via ani.pm" di sheet pemutar:** toggle (= Sumber ani.pm) sesuai desain, atau aksi "pindah sekarang" seperti sekarang, atau keduanya?
3. **Item Menu yang tidak ada di desain** (Filter, Genre, Musim, Ping, Riwayat, Perintah): pindahkan ke grup "Lainnya", atau sembunyikan karena sudah ada di chip Jelajah?
4. **Grid bento** menggantikan Grid poster yang sekarang, atau ditambahkan sebagai pilihan keempat?

### Keputusan yang diambil saat implementasi
1. **Font:** tetap font sistem + monospace sistem, tanpa file font tambahan.
2. **"Putar via ani.pm":** berupa toggle di sheet Pengaturan pemutar (= Menu → Sumber ani.pm, berlaku untuk pemutaran berikutnya). Aksi "putar via ani.pm (cadangan)" tetap ada di menu server.
3. **Item Menu di luar desain:** dipindah ke grup "Lainnya" di Menu TV.
4. **Grid bento:** menggantikan pilihan "Grid" lama (hero + kisi poster vertikal). Tidak ada pilihan keempat.
