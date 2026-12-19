package com.edubrain.mobile.storage

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs

data class DeviceSnapshot(
    val deviceModel: String,
    val androidSdk: Int,
    val supportedAbis: List<String>,
    val totalRamBytes: Long,
    val availRamBytes: Long,
    val lowMemory: Boolean,
    val storageTotalBytes: Long,
    val storageFreeBytes: Long,
) {
    val usedRamBytes: Long get() = (totalRamBytes - availRamBytes).coerceAtLeast(0L)
    val usedStorageBytes: Long get() = (storageTotalBytes - storageFreeBytes).coerceAtLeast(0L)
    val primaryAbi: String get() = supportedAbis.firstOrNull() ?: "tidak diketahui"
    val isArm64Supported: Boolean get() = supportedAbis.contains("arm64-v8a")
}

object DeviceStatusReader {
    fun read(context: Context): DeviceSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val stat = StatFs(Environment.getDataDirectory().path)
        return DeviceSnapshot(
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidSdk = Build.VERSION.SDK_INT,
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
            totalRamBytes = mi.totalMem,
            availRamBytes = mi.availMem,
            lowMemory = mi.lowMemory,
            storageTotalBytes = stat.totalBytes,
            storageFreeBytes = stat.availableBytes,
        )
    }
}
