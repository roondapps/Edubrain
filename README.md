# EDU BRAIN MOBILE

EDU BRAIN adalah aplikasi AI Android **offline-first** dengan inferensi lokal melalui llama.cpp/JNI dan model Qwen3 1.7B Q4_K_M yang disertakan dalam APK. Aplikasi menyediakan percakapan lokal, riwayat, serta Dispatcher untuk mengklasifikasikan instruksi, menyusun subtugas, menjalankan subtugas secara berurutan, memvalidasi keluaran, dan menyimpan hasil ke database lokal.

## Status pengembangan

- **Phase 1:** fondasi aplikasi, proyek/ide, pengaturan perangkat, dan CI — telah diuji pengguna.
- **Phase 2:** fondasi model GGUF, checksum SHA-256, llama.cpp/JNI, dan riwayat percakapan — implementasi tersedia; inferensi pada perangkat fisik tetap perlu dikonfirmasi.
- **Phase 3:** Dispatcher, antrean prioritas, rencana subtugas, progres streaming, pembatalan, validasi hasil, memori lokal, dan riwayat pekerjaan — implementasi serta build CI tersedia; penerimaan akhir pada perangkat fisik masih menunggu pengujian.

## Batasan yang perlu diketahui

- APK hasil CI mengemas model Qwen3 1.7B Q4_K_M (sekitar 1,28 GB); saat pertama dibuka model disalin ke penyimpanan privat dan diverifikasi dengan SHA-256.
- Build CI mengunduh model dari Hugging Face dan memverifikasi SHA-256 sebelum memasukkannya ke APK. Setelah instalasi, inferensi berjalan lokal tanpa unduh model atau panggilan AI eksternal.
- Ukuran APK menjadi besar dan perangkat memerlukan ruang kosong untuk APK serta salinan model di penyimpanan aplikasi.
- Dispatcher saat ini adalah orkestrator tugas berbasis model lokal, bukan eksekutor shell, browser, atau IDE. Klaim riset eksternal tidak diverifikasi otomatis ketika offline.
- Kecepatan token, konsumsi RAM, stabilitas native, dan migrasi database perlu diuji pada perangkat Android arm64 yang sebenarnya.

## Build

GitHub Actions membangun debug APK untuk ABI `arm64-v8a` dan menjalankan unit test. Unduh artifact `edubrain-debug-apk` dari workflow run yang sukses. Panduan instalasi: [docs/installation/INSTALL.md](docs/installation/INSTALL.md).

## Dokumen

- [Phase 1](docs/architecture/phase1.md)
- [Phase 2](docs/architecture/phase2.md)
- [Phase 3](docs/architecture/phase3-dispatcher.md)
- [Instalasi dan pengujian perangkat](docs/installation/INSTALL.md)
