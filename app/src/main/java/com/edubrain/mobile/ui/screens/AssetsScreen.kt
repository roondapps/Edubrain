package com.edubrain.mobile.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.edubrain.mobile.database.AssetEntity
import com.edubrain.mobile.ui.viewmodel.AssetRegistryViewModel
import com.edubrain.mobile.ui.components.FilamentGlbPreview

@Composable
fun AssetsScreen() {
    val viewModel: AssetRegistryViewModel = viewModel()
    val assets by viewModel.assets.collectAsState()
    val message by viewModel.message.collectAsState()
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importMedia)
    }

    var search by remember { mutableStateOf("") }
    var previewPath by remember { mutableStateOf<String?>(null) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("CHARACTER") }
    var filePath by remember { mutableStateOf("") }
    var characterId by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var formVisible by remember { mutableStateOf(false) }

    fun clearForm() {
        editingId = null
        name = ""
        type = "CHARACTER"
        filePath = ""
        characterId = ""
        tags = ""
        notes = ""
        formVisible = false
    }

    fun editAsset(asset: AssetEntity) {
        editingId = asset.id
        name = asset.name
        type = asset.type
        filePath = asset.filePath
        characterId = asset.characterId.orEmpty()
        tags = asset.tags
        notes = asset.notes
        formVisible = true
    }

    val visibleAssets = assets.filter { asset ->
        val query = search.trim()
        query.isEmpty() || listOf(
            asset.name, asset.type, asset.filePath, asset.characterId.orEmpty(), asset.tags, asset.notes,
        ).any { it.contains(query, ignoreCase = true) }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Asset Registry", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Katalog metadata aset yang dapat digunakan ulang oleh proyek video. Data tersimpan lokal di ponsel.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Cari nama, jenis, tag, atau ID karakter") },
            singleLine = true,
        )
        Button(
            onClick = {
                if (formVisible) clearForm() else formVisible = true
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (formVisible) "Tutup formulir" else "Tambah aset") }
        OutlinedButton(
            onClick = { importLauncher.launch(arrayOf("image/*", "audio/*", "video/*", "model/gltf-binary", "application/octet-stream")) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Impor gambar, audio, video, atau model 3D .glb") }

        if (formVisible) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        if (editingId == null) "Data aset baru" else "Edit metadata aset",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Nama aset *") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = type,
                        onValueChange = { type = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Jenis: CHARACTER, ENVIRONMENT, IMAGE, AUDIO, VIDEO, OTHER") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = filePath,
                        onValueChange = { filePath = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Lokasi file lokal (opsional)") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = characterId,
                        onValueChange = { characterId = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("ID Character Bible (opsional)") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = tags,
                        onValueChange = { tags = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Tag, pisahkan dengan koma") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Catatan") },
                        minLines = 2,
                    )
                    Button(
                        onClick = {
                            viewModel.saveAsset(editingId, name, type, filePath, characterId, tags, notes)
                            if (name.isNotBlank()) clearForm()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Simpan metadata") }
                    Text(
                        "File yang diimpor disalin ke penyimpanan internal aplikasi. Batas ukuran setiap file 250 MB.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }

        message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

        Text("Aset tersimpan: ${assets.size}", style = MaterialTheme.typography.titleMedium)
        if (visibleAssets.isEmpty()) {
            Text(
                if (assets.isEmpty()) "Belum ada aset. Tambahkan metadata karakter, lingkungan, gambar, audio, video, atau model 3D."
                else "Tidak ada aset yang cocok dengan pencarian.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        visibleAssets.forEach { asset ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(asset.name, style = MaterialTheme.typography.titleMedium)
                    Text(asset.type, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    if (asset.filePath.isNotBlank()) Text("File: ${asset.filePath}", style = MaterialTheme.typography.bodySmall)
                    if (!asset.characterId.isNullOrBlank()) Text("Character ID: ${asset.characterId}", style = MaterialTheme.typography.bodySmall)
                    if (asset.tags.isNotBlank()) Text("Tag: ${asset.tags}", style = MaterialTheme.typography.bodySmall)
                    if (asset.notes.isNotBlank()) Text(asset.notes, style = MaterialTheme.typography.bodyMedium)
                    if (asset.type == "MODEL" && asset.filePath.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                previewPath = if (previewPath == asset.filePath) null else asset.filePath
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (previewPath == asset.filePath) "Tutup pratinjau 3D" else "Pratinjau model 3D") }
                        if (previewPath == asset.filePath) {
                            Text("Renderer 3D Filament · file lokal .glb", style = MaterialTheme.typography.bodySmall)
                            FilamentGlbPreview(
                                filePath = asset.filePath,
                                modifier = Modifier.fillMaxWidth().height(280.dp),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { editAsset(asset) }) { Text("Edit") }
                        OutlinedButton(onClick = { viewModel.deleteAsset(asset.id) }) { Text("Hapus") }
                    }
                }
            }
        }
    }
}
