package com.edubrain.mobile.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.edubrain.mobile.ui.viewmodel.CreateViewModel

@Composable
fun CreateScreen(viewModel: CreateViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importModel(uri, context.contentResolver)
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Simpan ide proyek Anda.", style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(
            value = state.title,
            onValueChange = viewModel::onTitleChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Judul ide") },
        )
        OutlinedTextField(
            value = state.description,
            onValueChange = viewModel::onDescriptionChange,
            modifier = Modifier.fillMaxWidth(),
            minLines = 4,
            label = { Text("Deskripsi ide") },
        )
        Button(onClick = viewModel::save, enabled = !state.saving) {
            Text(if (state.saving) "Menyimpan..." else "Simpan")
        }
        state.message?.let {
            Text(
                it,
                color = if (state.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }

        Divider()
        Text("Asisten AI lokal", style = MaterialTheme.typography.titleLarge)
        Text(
            "Model tetap di perangkat. Pilih sendiri file GGUF yang sudah Anda miliki; model tidak disertakan dalam APK.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = { modelPicker.launch(arrayOf("*/*")) },
            enabled = !state.aiBusy,
        ) { Text("Impor model GGUF dari perangkat") }
        state.models.forEach { model ->
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                RadioButton(
                    selected = state.selectedModelName == model.fileName,
                    onClick = { if (model.isIntact) viewModel.selectModel(model.fileName) },
                    enabled = model.isIntact && !state.aiBusy,
                )
                Column {
                    Text(model.fileName)
                    Text(
                        if (model.isIntact) "${model.sizeBytes / (1024 * 1024)} MB · SHA-256 valid"
                        else "GGUF/checksum tidak valid",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (model.isIntact) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        OutlinedTextField(
            value = state.aiPrompt,
            onValueChange = viewModel::onAiPromptChange,
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            label = { Text("Tanyakan sesuatu") },
            enabled = !state.aiBusy,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = viewModel::generate, enabled = !state.aiBusy) {
                Text("Jalankan AI lokal")
            }
            if (state.aiBusy) {
                TextButton(onClick = viewModel::cancelGeneration) { Text("Batalkan") }
            }
        }
        state.loadedModelName?.let { loadedModel ->
            Text("Dimuat di memori: $loadedModel", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = viewModel::unloadModel, enabled = !state.aiBusy) {
                Text("Lepas model dari memori")
            }
        }
        state.aiMessage?.let {
            Text(
                it,
                color = if (state.aiError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
        if (state.aiResponse.isNotEmpty()) {
            Text("Jawaban", style = MaterialTheme.typography.titleMedium)
            Text(state.aiResponse)
        }
        Divider()
        Text("Dispatcher", style = MaterialTheme.typography.titleLarge)
        Text(
            "Kirim pekerjaan untuk diklasifikasikan, direncanakan, dijalankan, dan dicatat secara lokal.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = state.dispatcherPrompt,
            onValueChange = viewModel::onDispatcherPromptChange,
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            label = { Text("Perintah untuk Dispatcher") },
            enabled = !state.dispatcherBusy && !state.aiBusy,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = viewModel::submitDispatcherTask,
                enabled = !state.dispatcherBusy && !state.aiBusy,
            ) { Text("Jalankan Dispatcher") }
            if (state.dispatcherBusy) {
                TextButton(onClick = viewModel::cancelDispatcherTask) { Text("Batalkan tugas") }
            }
        }
        state.dispatcherStatus?.let { status ->
            Text(
                status,
                color = if (status.contains("gagal", ignoreCase = true)) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
            )
        }
        if (state.dispatcherOutput.isNotEmpty()) {
            Text("Hasil Dispatcher", style = MaterialTheme.typography.titleMedium)
            Text(state.dispatcherOutput)
        }
        if (state.conversation.isNotEmpty()) {
            Text("Riwayat percakapan", style = MaterialTheme.typography.titleMedium)
            state.conversation.takeLast(8).forEach { message ->
                Text(
                    "${if (message.role == "user") "Anda" else "EDU BRAIN"}: ${message.content}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
