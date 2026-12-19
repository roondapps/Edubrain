package com.edubrain.mobile.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Halaman jujur untuk menu yang fungsinya belum dibangun. Tidak ada tombol palsu. */
@Composable
fun StatusPage(title: String, status: String, detail: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(status, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(detail, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun AssetsScreen() = StatusPage(
    "Assets",
    "Belum diimplementasikan",
    "Penyimpanan aset (karakter, gambar, audio, video) belum diimplementasikan.",
)

@Composable
fun ChannelScreen() = StatusPage(
    "Channel",
    "Belum diimplementasikan",
    "Integrasi YouTube belum diimplementasikan.",
)

@Composable
fun BusinessScreen() = StatusPage(
    "Business",
    "Belum diimplementasikan",
    "Fitur bisnis dan monetisasi belum diimplementasikan.",
)
