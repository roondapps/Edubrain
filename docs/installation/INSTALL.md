# Instalasi tanpa PC

1. Push proyek ke GitHub (browser atau git di NetHunter Rootless).
2. Tab Actions: workflow "Android Build" berjalan otomatis saat push, atau jalankan manual (Run workflow).
3. Setelah hijau, buka run tersebut > Artifacts > `edubrain-debug-apk`, unduh, ekstrak zip, pasang APK.
4. Jika gagal: buka langkah yang merah untuk log, atau unduh artifact `unit-test-reports`.

## Status model lokal

Model GGUF tidak disertakan dalam APK. Pengguna harus memilih file `.gguf` sendiri
melalui pemilih dokumen Android; file disalin ke penyimpanan privat aplikasi dan
checksum SHA-256 diperiksa sebelum dimuat. Belum ada fitur unduh model dari aplikasi.
Inferensi Qwen3 1.7B Q4_K_M masih memerlukan pengujian pada perangkat Android arm64
sebelum dapat dinyatakan lulus.
