# Instalasi dan pengujian perangkat

## Instalasi APK tanpa PC

1. Buka repository GitHub dan pilih tab **Actions**.
2. Buka workflow run terbaru dengan status hijau.
3. Pada bagian **Artifacts**, unduh `edubrain-debug-apk`.
4. Ekstrak ZIP dan instal APK di perangkat Android arm64.
5. Jika instalasi ditolak, periksa izin instalasi aplikasi dari sumber tersebut pada Android.

Jika build gagal, buka langkah berwarna merah pada workflow. Artifact `unit-test-reports` berisi laporan pengujian otomatis.

## Impor model lokal

1. Siapkan file model berformat GGUF yang kompatibel dengan build llama.cpp aplikasi.
2. Buka menu **Create** lalu **Impor model GGUF dari perangkat**.
3. Pilih file `.gguf` dari penyimpanan perangkat.
4. Tunggu sampai impor dan checksum SHA-256 selesai.
5. Pilih model yang bertanda checksum valid, lalu ajukan pertanyaan sederhana dalam Bahasa Indonesia.

Model GGUF tidak disertakan dalam APK. File disalin ke penyimpanan privat aplikasi. Aplikasi tidak mengunduh model secara otomatis.

## Pengujian Phase 3

Lakukan pengujian berikut secara berurutan:

- [ ] Model GGUF valid berhasil diimpor.
- [ ] File GGUF tidak valid atau checksum rusak ditolak.
- [ ] Model dapat dimuat, menjawab, lalu dilepas dari memori.
- [ ] Jawaban percakapan berbahasa Indonesia dan tidak menampilkan kanal internal.
- [ ] Perintah Dispatcher satu langkah selesai dan masuk ke Riwayat Dispatcher.
- [ ] Perintah multi-langkah menampilkan progres dan menyelesaikan langkah secara berurutan.
- [ ] Tombol Batalkan menghentikan tugas.
- [ ] Timeout menampilkan pesan kegagalan yang jelas dan aplikasi tetap responsif.
- [ ] Riwayat tetap tersedia setelah aplikasi ditutup dan dibuka kembali.

## Catatan hasil uji perangkat

Catat nilai aktual, jangan memperkirakannya:

- Model dan kuantisasi:
- Ukuran file GGUF:
- Waktu impor:
- Waktu pemuatan model:
- Kecepatan generasi (token/detik):
- RAM tersedia sebelum dan sesudah memuat:
- Hasil pertanyaan Bahasa Indonesia:
- Hasil Dispatcher multi-langkah:
- Hasil pembatalan dan pembukaan ulang aplikasi:

Inferensi fisik, token per detik, konsumsi RAM, dan migrasi database harus dikonfirmasi pada perangkat Android arm64. Build CI yang sukses tidak otomatis membuktikan hal-hal tersebut.
