package com.edubrain.mobile.braincore.dispatcher

import com.edubrain.mobile.ai.LocalModel
import com.edubrain.mobile.storage.DeviceSnapshot
import com.edubrain.mobile.storage.DeviceStatusReader
import android.content.Context

data class ResourceAssessment(
    val snapshot: DeviceSnapshot,
    val estimatedWorkingSetBytes: Long,
    val canLoad: Boolean,
)

class DispatcherResourceManager(
    private val readSnapshot: () -> DeviceSnapshot,
) {
    constructor(context: Context) : this({ DeviceStatusReader.read(context.applicationContext) })

    fun assess(model: LocalModel): ResourceAssessment {
        val snapshot = readSnapshot()
        val margin = maxOf(MIB * 768, model.sizeBytes / 2)
        val estimate = if (Long.MAX_VALUE - model.sizeBytes < margin) Long.MAX_VALUE
        else model.sizeBytes + margin
        return ResourceAssessment(
            snapshot = snapshot,
            estimatedWorkingSetBytes = estimate,
            canLoad = !snapshot.lowMemory && snapshot.availRamBytes >= estimate,
        )
    }

    private companion object {
        const val MIB = 1024L * 1024L
    }
}
