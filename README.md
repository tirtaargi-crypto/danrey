# SUPERCAM — Fase 4 (galeri, pengaturan tersimpan, timer/burst/HDR, Liquid Glass)
Developer: DanRey · Kotlin · Jetpack Compose · CameraX + Camera2 · MVVM · DataStore

## Build
Android Studio (Ladybug+), Sync, jalankan di perangkat fisik. Izin: kamera (wajib), mikrofon (opsional).
Gradle wrapper: Android Studio mengunduh Gradle 8.9 dari gradle-wrapper.properties.

## Fase 1–3 (tetap)
Deteksi lensa, preview, fokus/zoom, EV, kontrol manual Pro, histogram/zebra/peaking/level,
AE/AF lock, video 4K60 (paksa + fallback), Live Photo (Motion Photo), stabilisasi OIS/EIS/Enhanced.

## Fase 4
**Galeri internal** (tap thumbnail di kiri-bawah)
- Grid foto/video/Live, filter Semua/Foto/Video/Live/Favorit, penampil layar penuh (swipe),
  pemutar video, putar klip Live (tombol LIVE atau tekan lama), favorit, bagikan, hapus (dengan konfirmasi).
- Panel info: ISO, shutter, focal length (+setara 35mm), aperture, EV (EXIF), serta durasi/resolusi/fps/bitrate video.
- Kamera dilepas selama galeri terbuka (hemat baterai) dan dipasang lagi saat kembali.
- Media dibaca dari MediaStore (berkas bernama SUPERCAM*), kualitas & resolusi asli tidak diubah.

**Pengaturan tersimpan (DataStore)** (ikon gerigi di kiri-bawah preview)
- Kamera: Live Photo, HDR (scene mode HDR perangkat, hanya bila didukung), timer, burst, grid & level.
- Antarmuka: intensitas kaca, transparansi kaca, kecepatan animasi, haptik, suara shutter.
- Penyimpanan: lokasi (Pictures/Movies atau DCIM), folder per tanggal, info penyimpanan.
- Video (resolusi, fps, bitrate, audio) dan stabilisasi juga tersimpan.

**Timer & Burst**: tombol timer (Mati/3/10 dtk) dengan hitung mundur; tahan shutter = burst (5/10/20).

**Liquid Glass**: material translusen + highlight spekular + highlight tepi, dikendalikan oleh
intensitas/transparansi/kecepatan animasi; spring pada tombol mengikuti kecepatan animasi.

## Catatan jujur
- Belum diuji di perangkat dan tidak dikompilasi di lingkungan pembuatan (tanpa Android SDK).
- **RAW/DNG belum ada**: API RAW CameraX tidak bisa saya verifikasi tanpa kompiler, jadi ditunda
  daripada berisiko merusak build. Format gambar saat ini JPEG kualitas maksimum.
- **Resolusi foto/aspect ratio** belum bisa diubah (preview & capture 4:3 penuh sensor).
- **Blur latar real-time di atas preview kamera tidak dibuat** (mahal di GPU dan menurunkan ketajaman);
  efek kaca memakai tint, spekular, dan highlight tepi.
- HDR memakai CONTROL_SCENE_MODE_HDR; banyak HP modern tidak menyediakannya (opsi dimatikan & dijelaskan).
- Hapus media: berkas dibuat aplikasi ini sehingga dihapus langsung; media buatan app lain tidak ditampilkan.
- Tidak ada zoom cubit di penampil foto.
