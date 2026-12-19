package com.edubrain.mobile.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.edubrain.mobile.ui.viewmodel.SettingsViewModel
import com.edubrain.mobile.util.formatBytes

@Composable
fun SettingsScreen(viewModel: SettingsViewModel = viewModel()) {
    val s by viewModel.snapshot.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Section("Perangkat")
        InfoRow("Model", s.deviceModel)
        InfoRow("Android SDK", s.androidSdk.toString())

        Section("RAM")
        InfoRow("Total", formatBytes(s.totalRamBytes))
        InfoRow("Tersedia", formatBytes(s.availRamBytes))
        InfoRow("Terpakai", formatBytes(s.usedRamBytes))
        InfoRow("Memori rendah", if (s.lowMemory) "Ya" else "Tidak")

        Section("Penyimpanan internal")
        InfoRow("Total", formatBytes(s.storageTotalBytes))
        InfoRow("Kosong", formatBytes(s.storageFreeBytes))
        InfoRow("Terpakai", formatBytes(s.usedStorageBytes))

        Section("Arsitektur")
        InfoRow("ABI utama", s.primaryAbi)
        InfoRow("ABI didukung", s.supportedAbis.joinToString(", "))
        InfoRow("arm64-v8a", if (s.isArm64Supported) "Didukung" else "Tidak didukung")

        Button(onClick = viewModel::refresh) { Text("Segarkan") }
        Text(
            "RAM terpakai dihitung dari total dikurangi tersedia menurut sistem Android.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}
