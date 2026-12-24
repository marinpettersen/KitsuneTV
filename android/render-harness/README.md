# Render layar tanpa perangkat

Merender layar HP dan TV ke PNG dengan Robolectric, tanpa emulator atau perangkat. Uji TV juga memeriksa perpindahan fokus D-pad di Beranda Grid. Proyek ini terpisah dari `android/` dan tidak ikut ke APK.

Backend `127.0.0.1:8767` dipalsukan di dalam proses uji. Data di `fixtures/` adalah contoh, dan gambarnya dibuat saat uji berjalan.

## Menjalankan

Butuh JDK 17 dan Android SDK (`ANDROID_HOME`, atau `sdk.dir` di `local.properties`). Dari folder `android/`:

```bash
./gradlew -p render-harness testMobileDebugUnitTest
./gradlew -p render-harness testTvDebugUnitTest
```

PNG tersimpan di `render-harness/app/build/shots`.

- `-Phasil=<folder>`: simpan PNG di folder lain.
- `-Psumber=<folder android/app/src>`: render kode dari checkout lain, untuk membandingkan sebelum dan sesudah.
- `-Pbanner=`, `-Pposter=`, dan `-Pbackdrop=<url https>`: gambar asli untuk layar detail TV, pengganti gambar contoh.

Di keluaran uji TV, baris `OK` berarti fokus sesuai harapan dan `BEDA` berarti tidak sesuai. `BEDA` tidak menggagalkan uji.

Hasil render tidak menggantikan uji di perangkat asli.
