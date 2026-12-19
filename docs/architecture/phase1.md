# Arsitektur Phase 1

MVVM dalam satu modul Gradle `:app`; modularitas lewat paket:

- `ui/screens`, `ui/navigation`, `ui/theme`: Compose, tanpa logika bisnis.
- `ui/viewmodel`: state (StateFlow) untuk Create, Projects, Settings.
- `repository`: `ProjectRepository` (satu-satunya pintu ke DAO).
- `database`: Room (`ProjectEntity`, `ProjectDao`, `AppDatabase`).
- `domain`: `ProjectInputValidator`.
- `storage`: `DeviceStatusReader` (ActivityManager.MemoryInfo, StatFs, Build.SUPPORTED_ABIS).
- `util`: `formatBytes`.
- `braincore/dispatcher`: `PriorityTaskQueue` (fondasi Dispatcher; belum ada eksekusi tugas).

Versi: Gradle 8.9, AGP 8.5.2, Kotlin 2.0.20 + Compose Compiler Gradle Plugin 2.0.20,
KSP 2.0.20-1.0.25, Compose BOM 2024.09.00, Room 2.6.1, Navigation 2.8.0,
Lifecycle 2.8.5, Coroutines 1.8.1, JUnit 4.13.2, JDK 17.

Catatan ABI: `abiFilters = arm64-v8a` baru berpengaruh saat ada pustaka native (llama.cpp, Phase 2).
Phase 1 murni bytecode, sehingga APK-nya sendiri tidak memuat folder `lib/`.
