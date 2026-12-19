package com.edubrain.mobile.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.edubrain.mobile.storage.DeviceSnapshot
import com.edubrain.mobile.storage.DeviceStatusReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val _snapshot = MutableStateFlow(DeviceStatusReader.read(app))
    val snapshot: StateFlow<DeviceSnapshot> = _snapshot.asStateFlow()

    fun refresh() {
        _snapshot.value = DeviceStatusReader.read(getApplication())
    }
}
