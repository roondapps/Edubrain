# Phase 3 — Dispatcher

## Implementasi

- `DispatcherContainer` berbagi Room database, pengelola model GGUF, engine llama.cpp, dan router model yang dilindungi mutex.
- Router hanya memilih model dengan checksum valid, memeriksa perkiraan kebutuhan RAM, dan menerapkan timeout pada pemilihan model, pemuatan model, serta generasi token.
- `IndonesianIntentEngine` mengklasifikasikan instruksi ke kategori pertanyaan, riset, penulisan, analisis, coding, perencanaan, kreatif, pendidikan, dan manajemen proyek.
- `StructuredTaskPlanner` memecah daftar langkah dan frasa urutan yang eksplisit menjadi subtugas.
- `PriorityTaskQueue` menyimpan antrean dan sinkronisasi thread di Kotlin; pemilihan tugas siap (prioritas tertinggi, lalu FIFO, sambil melewati dependensi yang belum selesai) dijalankan oleh Rust melalui JNI. Fallback Kotlin/C++ mempertahankan perilaku yang sama jika library Rust tidak tersedia.
- `DispatcherExecutionEngine` mengirim progres melalui Flow, menjalankan subtugas sesuai dependensi, memakai timeout dan satu percobaan ulang terbatas, mendukung pembatalan, memvalidasi hasil, serta menyimpan status dan hasil.
- Room schema versi 3 menambahkan riwayat tugas dan memori bertipe melalui migrasi non-destruktif versi 2 ke 3.
- Menu Create menyediakan impor GGUF, percakapan AI lokal, dan Dispatcher. Menu Projects menampilkan riwayat pekerjaan Dispatcher dan ide tersimpan.
- Jawaban final tervalidasi disimpan ke riwayat percakapan dan memori lokal. Kanal internal Qwen3 disaring oleh `Qwen3OutputParser`.

## Hasil CI

Workflow Android menjalankan unit test, kompilasi native arm64, build debug APK, dan mengunggah artifact APK serta laporan test. Timeout router juga memiliki regression test untuk kasus pemuatan model yang macet. Hasil CI yang hijau hanya membuktikan kompilasi dan test otomatis; bukan bukti bahwa inferensi native sudah berhasil pada HP pengguna.

## Kriteria penerimaan perangkat

Phase 3 belum boleh dinyatakan selesai sebelum semua hal berikut diuji pada HP Android arm64:

1. Impor file GGUF yang valid melalui pemilih dokumen Android.
2. File model muncul sebagai valid setelah pemeriksaan SHA-256; file rusak ditolak.
3. Model dapat dimuat dan dilepas dari memori tanpa aplikasi crash.
4. Pertanyaan sederhana menghasilkan jawaban Bahasa Indonesia yang terlihat lengkap, tanpa kanal `analysis` atau `think`.
5. Dispatcher menjalankan instruksi multi-langkah, menampilkan progres, dan menyimpan hasil final.
6. Pembatalan menghentikan generasi dan tidak menyimpan jawaban parsial sebagai hasil final.
7. Timeout saat pemuatan atau generasi memberi pesan yang jelas dan aplikasi tetap dapat digunakan.
8. Riwayat pekerjaan tetap ada setelah aplikasi ditutup dan dibuka kembali.
9. Database pengguna versi sebelumnya berhasil bermigrasi tanpa kehilangan ide dan percakapan.
10. Catat model/kuantisasi, ukuran file, waktu pemuatan, token per detik, RAM tersedia, dan hasil uji berulang.

## Batasan saat ini

- Model tidak dibundel atau diunduh oleh APK; pengguna menyediakan file GGUF.
- Dispatcher tidak menjalankan perintah shell, mengendalikan aplikasi lain, atau melakukan pencarian web otomatis. Kategori riset hanya menyusun jawaban berdasarkan pengetahuan model lokal kecuali pengguna memberikan sumber.
- Estimasi RAM bersifat konservatif dan bukan pengganti pengukuran penggunaan memori aktual.
- Pengujian fake-backed tidak membuktikan kompatibilitas seluruh model GGUF atau stabilitas llama.cpp pada perangkat fisik.
