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
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.edubrain.mobile.video.VideoProjectDraft
import com.edubrain.mobile.video.VideoPromptPlanner

@Composable
fun VideoStudioScreen() {
    var prompt by remember { mutableStateOf("") }
    var aspectRatio by remember { mutableStateOf("16:9") }
    var draft by remember { mutableStateOf<VideoProjectDraft?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val planner = remember { VideoPromptPlanner() }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Video Studio", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Tulis ide video dalam Bahasa Indonesia. EDU BRAIN akan menyusunnya menjadi draft storyboard secara offline.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it; error = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Perintah video") },
            placeholder = { Text("Contoh: Buat video edukasi bisnis 3D selama 2 menit tentang mengelola modal usaha...") },
            minLines = 4,
        )
        Text("Format video", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("16:9", "9:16", "1:1").forEach { ratio ->
                if (aspectRatio == ratio) {
                    Button(onClick = { aspectRatio = ratio }) { Text(ratio) }
                } else {
                    OutlinedButton(onClick = { aspectRatio = ratio }) { Text(ratio) }
                }
            }
        }
        Button(
            onClick = {
                runCatching { planner.createDraft(prompt, aspectRatio = aspectRatio) }
                    .onSuccess { draft = it; error = null }
                    .onFailure { error = it.message ?: "Tidak dapat membuat storyboard." }
            },
            enabled = prompt.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Buat storyboard")
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        draft?.let { project ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Draft storyboard siap", style = MaterialTheme.typography.titleMedium)
                    Text(project.title, style = MaterialTheme.typography.titleSmall)
                    Text("Gaya: ${project.visualStyle.name.replace('_', ' ')}")
                    Text("Durasi target: ${project.targetDurationSeconds} detik")
                    Text("Rasio: ${project.aspectRatio} • ${project.scenes.size} adegan")
                    Text(
                        "Ini masih storyboard, belum berupa video MP4. Pembuatan aset, animasi, audio, dan rendering akan ditambahkan pada tahap berikutnya.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            project.scenes.forEach { scene ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text("${scene.index}. ${scene.title}", style = MaterialTheme.typography.titleSmall)
                        Text("Narasi: ${scene.narration}")
                        Text("Visual: ${scene.visualDirection}", style = MaterialTheme.typography.bodySmall)
                        Text("Kamera: ${scene.cameraDirection}", style = MaterialTheme.typography.bodySmall)
                        Text("Durasi: ${scene.durationSeconds} detik", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
