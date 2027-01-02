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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.LinearProgressIndicator
import com.edubrain.mobile.ui.components.SceneAnimationPreview
import com.edubrain.mobile.ui.components.Scene3DAnimationPreview
import com.edubrain.mobile.ui.components.AudioClipPreviewButton
import com.edubrain.mobile.ui.components.AudioTimelinePlaybackButton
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
import com.edubrain.mobile.ui.viewmodel.VideoStudioViewModel
import com.edubrain.mobile.video.CharacterBible
import com.edubrain.mobile.video.AudioClipDraft
import com.edubrain.mobile.video.AudioTimelineEngine
import com.edubrain.mobile.video.AnimationKeyframe
import com.edubrain.mobile.video.AnimationProperty
import com.edubrain.mobile.video.KeyframeInterpolation
import com.edubrain.mobile.video.SceneAnimationEngine
import com.edubrain.mobile.video.SceneAnimationTrack
import com.edubrain.mobile.video.VideoProjectCodec
import com.edubrain.mobile.video.VideoProjectDraft
import com.edubrain.mobile.video.VideoPromptPlanner
import com.edubrain.mobile.video.SceneTimelineEngine
import com.edubrain.mobile.video.VideoExportPreflightEngine
import java.text.DateFormat
import java.util.Date
import java.util.UUID

@Composable
fun VideoStudioScreen() {
    val viewModel: VideoStudioViewModel = viewModel()
    val savedProjects by viewModel.projects.collectAsState()
    val availableAssets by viewModel.assets.collectAsState()
    val message by viewModel.message.collectAsState()
    val aiTreatment by viewModel.aiTreatment.collectAsState()
    val aiBusy by viewModel.aiBusy.collectAsState()
    val models by viewModel.models.collectAsState()
    val selectedModelName by viewModel.selectedModelName.collectAsState()
    val exportBusy by viewModel.exportBusy.collectAsState()
    val exportProgress by viewModel.exportProgress.collectAsState()
    var prompt by remember { mutableStateOf("") }
    var aspectRatio by remember { mutableStateOf("16:9") }
    var draft by remember { mutableStateOf<VideoProjectDraft?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val planner = remember { VideoPromptPlanner() }

    fun updateScene(index: Int, update: (com.edubrain.mobile.video.VideoSceneDraft) -> com.edubrain.mobile.video.VideoSceneDraft) {
        val current = draft ?: return
        draft = current.copy(
            scenes = current.scenes.map { scene -> if (scene.index == index) update(scene) else scene },
        )
    }

    fun updateCharacter(index: Int, update: (CharacterBible) -> CharacterBible) {
        val current = draft ?: return
        draft = current.copy(
            characters = current.characters.mapIndexed { itemIndex, character ->
                if (itemIndex == index) update(character) else character
            },
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Video Studio", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Tulis ide video dalam Bahasa Indonesia. Storyboard dapat disimpan secara lokal di ponsel.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it; error = null; viewModel.clearMessage() },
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
                    .onSuccess { draft = it; error = null; viewModel.loadTreatment(it.aiTreatment); viewModel.clearMessage() }
                    .onFailure { error = it.message ?: "Tidak dapat membuat storyboard." }
            },
            enabled = prompt.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Buat storyboard")
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        draft?.let { project ->
            val timeline = SceneTimelineEngine().compile(project, availableAssets)
            val audioTimeline = AudioTimelineEngine().compile(project, availableAssets, timeline)
            val animationPlan = SceneAnimationEngine().compile(project, timeline)
            val exportPreflight = VideoExportPreflightEngine().compile(
                project, availableAssets, timeline, animationPlan, audioTimeline,
            )
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Draft storyboard", style = MaterialTheme.typography.titleMedium)
                    Text(project.title, style = MaterialTheme.typography.titleSmall)
                    Text("Gaya: ${project.visualStyle.name.replace('_', ' ')}")
                    Text("Durasi target: ${project.targetDurationSeconds} detik")
                    Text("Rasio: ${project.aspectRatio} • ${project.scenes.size} adegan")
                    Text("Aset proyek", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Pilih aset dari katalog lokal untuk mengikatnya ke proyek ini. Referensi aset ikut tersimpan saat proyek disimpan.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (availableAssets.isEmpty()) {
                        Text("Belum ada aset. Impor gambar, audio, atau video melalui menu Assets.")
                    } else {
                        availableAssets.forEach { asset ->
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Checkbox(
                                    checked = asset.id in project.assetIds,
                                    onCheckedChange = { checked ->
                                        val ids = if (checked) project.assetIds + asset.id
                                        else project.assetIds - asset.id
                                        draft = project.copy(assetIds = ids.distinct())
                                    },
                                )
                                Column {
                                    Text(asset.name)
                                    Text("${asset.type} · ${asset.filePath}", style = MaterialTheme.typography.bodySmall)
                                    if (!asset.characterId.isNullOrBlank()) {
                                        Text("Character ID: ${asset.characterId}", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    Text("Aset terpilih: ${project.assetIds.size}", style = MaterialTheme.typography.labelMedium)
                    Text("Character Bible", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Tetapkan identitas visual dan suara karakter. Data ini ikut tersimpan dalam proyek dan menjadi acuan konsistensi adegan.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    project.characters.forEachIndexed { index, character ->
                        Text("Karakter ${index + 1}", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = character.name,
                            onValueChange = { value -> updateCharacter(index) { it.copy(name = value) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Nama karakter") },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = character.role,
                            onValueChange = { value -> updateCharacter(index) { it.copy(role = value) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Peran") },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = character.appearance,
                            onValueChange = { value -> updateCharacter(index) { it.copy(appearance = value) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Ciri fisik dan wajah") },
                            minLines = 2,
                        )
                        OutlinedTextField(
                            value = character.outfit,
                            onValueChange = { value -> updateCharacter(index) { it.copy(outfit = value) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Pakaian dan aksesori") },
                            minLines = 2,
                        )
                        OutlinedTextField(
                            value = character.colorPalette,
                            onValueChange = { value -> updateCharacter(index) { it.copy(colorPalette = value) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Palet warna") },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = character.voiceDescription,
                            onValueChange = { value -> updateCharacter(index) { it.copy(voiceDescription = value) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Deskripsi suara") },
                            minLines = 2,
                        )
                        OutlinedTextField(
                            value = character.personality,
                            onValueChange = { value -> updateCharacter(index) { it.copy(personality = value) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Kepribadian") },
                            minLines = 2,
                        )
                        OutlinedTextField(
                            value = character.continuityRules,
                            onValueChange = { value -> updateCharacter(index) { it.copy(continuityRules = value) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Aturan konsistensi") },
                            minLines = 2,
                        )
                        if (project.characters.size > 1) {
                            OutlinedButton(
                                onClick = {
                                    draft = project.copy(characters = project.characters.filterIndexed { itemIndex, _ -> itemIndex != index })
                                },
                            ) { Text("Hapus karakter ini") }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val current = draft ?: project
                            draft = current.copy(
                                characters = current.characters + CharacterBible(
                                    id = UUID.randomUUID().toString(),
                                    name = "Karakter ${current.characters.size + 1}",
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (project.characters.isEmpty()) "Tambah karakter pertama" else "Tambah karakter") }
                    Text("Model AI lokal", style = MaterialTheme.typography.titleSmall)
                    if (models.isEmpty()) {
                        Text("Belum ada model GGUF. Impor model melalui menu Create.")
                    } else {
                        models.forEach { model ->
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                RadioButton(
                                    selected = selectedModelName == model.fileName,
                                    onClick = { viewModel.selectModel(model.fileName) },
                                    enabled = model.isIntact && !aiBusy,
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
                    }
                    OutlinedButton(onClick = viewModel::refreshModels, enabled = !aiBusy) {
                        Text("Muat ulang daftar model")
                    }
                    Button(
                        onClick = { viewModel.generateAiTreatment(project) },
                        enabled = !aiBusy && selectedModelName != null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (aiBusy) "AI sedang bekerja..." else "Kembangkan dengan AI lokal")
                    }
                    if (aiBusy) {
                        OutlinedButton(onClick = viewModel::cancelAiTreatment) { Text("Batalkan AI") }
                    }
                    Button(
                        onClick = { viewModel.saveDraft(project.copy(aiTreatment = aiTreatment.ifBlank { project.aiTreatment })) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Simpan proyek")
                    }
                    if (aiTreatment.isNotBlank()) {
                        Text("Arahan produksi dari AI lokal", style = MaterialTheme.typography.titleMedium)
                        Text(aiTreatment)
                    }
                    Text(
                        "Ini masih storyboard, belum berupa video MP4. Pembuatan aset, animasi, audio, dan rendering menyusul.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Scene Timeline", style = MaterialTheme.typography.titleMedium)
                    Text("Durasi terhitung: ${formatTimelineTime(timeline.durationMillis)} · ${timeline.scenes.size} adegan")
                    if (timeline.issues.isEmpty()) {
                        Text("Struktur timeline valid.", color = MaterialTheme.colorScheme.primary)
                    } else {
                        timeline.issues.forEach { issue ->
                            Text("${issue.code}: ${issue.message}", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    timeline.scenes.forEach { segment ->
                        Text("Adegan ${segment.sceneIndex}: ${formatTimelineTime(segment.startMillis)} – ${formatTimelineTime(segment.endMillis)}")
                        timeline.assetClips.filter { it.sceneIndex == segment.sceneIndex }.forEach { clip ->
                            Text("  · ${clip.track.name}: ${clip.label}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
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
                        var keyframeTimeSeconds by remember(scene.index) { mutableStateOf("0") }
                        var keyframeValue by remember(scene.index) { mutableStateOf("0") }
                        var animationProperty by remember(scene.index) { mutableStateOf(AnimationProperty.POSITION_X) }
                        var interpolation by remember(scene.index) { mutableStateOf(KeyframeInterpolation.LINEAR) }
                        val sceneModelAssets = availableAssets.filter {
                            it.id in scene.assetIds && it.type == "MODEL" && it.filePath.isNotBlank()
                        }
                        val sceneAnimationPlan = remember(project, timeline) {
                            SceneAnimationEngine().compile(project, timeline)
                        }
                        Text("Editor keyframe", style = MaterialTheme.typography.labelLarge)
                        Text("Atur nilai properti pada waktu tertentu. Keyframe disimpan di proyek.", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                val values = AnimationProperty.entries
                                animationProperty = values[(values.indexOf(animationProperty) + 1) % values.size]
                            }) { Text(animationProperty.name) }
                            OutlinedButton(onClick = {
                                val values = KeyframeInterpolation.entries
                                interpolation = values[(values.indexOf(interpolation) + 1) % values.size]
                            }) { Text(interpolation.name) }
                        }
                        OutlinedTextField(
                            value = keyframeTimeSeconds,
                            onValueChange = { keyframeTimeSeconds = it.filter { char -> char.isDigit() } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Waktu keyframe (detik)") },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = keyframeValue,
                            onValueChange = { keyframeValue = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Nilai ${animationProperty.name}") },
                            singleLine = true,
                        )
                        Button(
                            onClick = {
                                val timeMillis = keyframeTimeSeconds.toLongOrNull()?.times(1_000L)
                                val value = keyframeValue.toDoubleOrNull()
                                if (timeMillis == null || value == null || !value.isFinite()) {
                                    error = "Waktu dan nilai keyframe harus berupa angka yang valid."
                                } else if (timeMillis !in 0L..(scene.durationSeconds.toLong() * 1_000L)) {
                                    error = "Waktu keyframe harus berada dalam durasi adegan."
                                } else {
                                    updateScene(scene.index) { current ->
                                        val targetAsset = sceneModelAssets.firstOrNull()
                                        val targetId = targetAsset?.id ?: "scene-${scene.index}-camera"
                                        val targetName = targetAsset?.name ?: "Kamera adegan ${scene.index}"
                                        val existing = current.animationTracks.firstOrNull {
                                            it.targetId == targetId && it.property == animationProperty
                                        }
                                        val updatedFrames = (existing?.keyframes.orEmpty()
                                            .filterNot { it.timeMillis == timeMillis } +
                                            AnimationKeyframe(timeMillis, value, interpolation))
                                            .sortedBy { it.timeMillis }
                                        val updatedTrack = SceneAnimationTrack(
                                            id = existing?.id ?: UUID.randomUUID().toString(),
                                            targetId = targetId,
                                            targetName = targetName,
                                            property = animationProperty,
                                            keyframes = updatedFrames,
                                        )
                                        val tracks = if (existing == null) {
                                            current.animationTracks + updatedTrack
                                        } else {
                                            current.animationTracks.map { if (it.id == existing.id) updatedTrack else it }
                                        }
                                        current.copy(animationTracks = tracks)
                                    }
                                    error = null
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Tambah / perbarui keyframe") }
                        val sceneTracks = scene.animationTracks
                        Text("Track tersimpan: ${sceneTracks.size} · Keyframe: ${sceneTracks.sumOf { it.keyframes.size }}")
                        sceneTracks.forEach { track ->
                            Text(
                                "${track.property.name}: ${track.keyframes.joinToString { "${it.timeMillis / 1_000.0}s=${it.value}" }}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        val previewLocalMillis = keyframeTimeSeconds.toLongOrNull()?.times(1_000L) ?: 0L
                        val previewValues = SceneAnimationEngine().sampleAt(
                            sceneAnimationPlan,
                            (timeline.scenes.firstOrNull { it.sceneIndex == scene.index }?.startMillis ?: 0L) +
                                previewLocalMillis.coerceIn(0L, scene.durationSeconds.toLong() * 1_000L),
                        ).filter { it.sceneIndex == scene.index }
                        if (previewValues.isNotEmpty()) {
                            Text(
                                "Sampel evaluasi: ${previewValues.joinToString { "${it.property.name}=${"%.3f".format(it.value)}" }}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        SceneAnimationPreview(
                            plan = sceneAnimationPlan,
                            sceneIndex = scene.index,
                            sceneStartMillis = timeline.scenes.firstOrNull { it.sceneIndex == scene.index }?.startMillis ?: 0L,
                            durationSeconds = scene.durationSeconds,
                        )
                        if (sceneModelAssets.isNotEmpty()) {
                            Text(
                                "Target keyframe 3D: ${sceneModelAssets.first().name}. Keyframe baru akan diterapkan ke model ini.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            sceneModelAssets.forEach { modelAsset ->
                                Scene3DAnimationPreview(
                                    filePath = modelAsset.filePath,
                                    targetId = modelAsset.id,
                                    targetName = modelAsset.name,
                                    plan = sceneAnimationPlan,
                                    sceneIndex = scene.index,
                                    sceneStartMillis = timeline.scenes.firstOrNull { it.sceneIndex == scene.index }?.startMillis ?: 0L,
                                    durationSeconds = scene.durationSeconds,
                                )
                            }
                        } else {
                            Text(
                                "Belum ada model .glb di adegan ini. Keyframe baru saat ini diarahkan ke kamera adegan.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text("Aset untuk adegan ini", style = MaterialTheme.typography.labelLarge)
                        val sceneEligibleAssets = availableAssets.filter { it.id in project.assetIds }
                        if (sceneEligibleAssets.isEmpty()) {
                            Text("Pilih aset proyek terlebih dahulu di bagian Aset proyek.")
                        } else {
                            sceneEligibleAssets.forEach { asset ->
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = asset.id in scene.assetIds,
                                        onCheckedChange = { checked ->
                                            updateScene(scene.index) { current ->
                                                val ids = if (checked) current.assetIds + asset.id else current.assetIds - asset.id
                                                val audioClips = when {
                                                    checked && asset.type.equals("AUDIO", ignoreCase = true) &&
                                                        current.audioClips.none { it.assetId == asset.id } ->
                                                        current.audioClips + AudioClipDraft(
                                                            id = UUID.randomUUID().toString(),
                                                            assetId = asset.id,
                                                            sourceEndMillis = current.durationSeconds.coerceAtLeast(1) * 1_000L,
                                                        )
                                                    !checked -> current.audioClips.filterNot { it.assetId == asset.id }
                                                    else -> current.audioClips
                                                }
                                                current.copy(assetIds = ids, audioClips = audioClips)
                                            }
                                        },
                                    )
                                    Text("${asset.name} · ${asset.type}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        val sceneAudioClips = scene.audioClips
                        if (sceneAudioClips.isNotEmpty()) {
                            Text("Pengaturan audio adegan", style = MaterialTheme.typography.labelLarge)
                            sceneAudioClips.forEach { clip ->
                                val audioAsset = availableAssets.firstOrNull { it.id == clip.assetId }
                                Text(audioAsset?.name ?: "Audio tidak ditemukan", style = MaterialTheme.typography.bodyMedium)
                                if (audioAsset != null) {
                                    AudioClipPreviewButton(
                                        filePath = audioAsset.filePath,
                                        sourceStartMillis = clip.sourceStartMillis,
                                        sourceEndMillis = clip.sourceEndMillis,
                                        volume = clip.volume,
                                        muted = clip.muted,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                OutlinedTextField(
                                    value = (clip.timelineStartMillis / 1_000L).toString(),
                                    onValueChange = { value ->
                                        value.toLongOrNull()?.takeIf { it >= 0L }?.let { seconds ->
                                            updateScene(scene.index) { current ->
                                                current.copy(audioClips = current.audioClips.map {
                                                    if (it.id == clip.id) it.copy(timelineStartMillis = seconds * 1_000L) else it
                                                })
                                            }
                                        }
                                    },
                                    label = { Text("Mulai pada detik ke-") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = (clip.sourceStartMillis / 1_000L).toString(),
                                    onValueChange = { value ->
                                        value.toLongOrNull()?.takeIf { it >= 0L }?.let { seconds ->
                                            updateScene(scene.index) { current ->
                                                current.copy(audioClips = current.audioClips.map {
                                                    if (it.id == clip.id) it.copy(sourceStartMillis = seconds * 1_000L) else it
                                                })
                                            }
                                        }
                                    },
                                    label = { Text("Potong sumber mulai detik ke-") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = (clip.sourceEndMillis / 1_000L).toString(),
                                    onValueChange = { value ->
                                        value.toLongOrNull()?.takeIf { it > 0L }?.let { seconds ->
                                            updateScene(scene.index) { current ->
                                                current.copy(audioClips = current.audioClips.map {
                                                    if (it.id == clip.id) it.copy(sourceEndMillis = seconds * 1_000L) else it
                                                })
                                            }
                                        }
                                    },
                                    label = { Text("Potong sumber sampai detik ke-") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = (clip.fadeInMillis / 1_000L).toString(),
                                    onValueChange = { value ->
                                        value.toLongOrNull()?.takeIf { it >= 0L }?.let { seconds ->
                                            updateScene(scene.index) { current ->
                                                current.copy(audioClips = current.audioClips.map {
                                                    if (it.id == clip.id) it.copy(fadeInMillis = seconds * 1_000L) else it
                                                })
                                            }
                                        }
                                    },
                                    label = { Text("Fade-in (detik)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = (clip.fadeOutMillis / 1_000L).toString(),
                                    onValueChange = { value ->
                                        value.toLongOrNull()?.takeIf { it >= 0L }?.let { seconds ->
                                            updateScene(scene.index) { current ->
                                                current.copy(audioClips = current.audioClips.map {
                                                    if (it.id == clip.id) it.copy(fadeOutMillis = seconds * 1_000L) else it
                                                })
                                            }
                                        }
                                    },
                                    label = { Text("Fade-out (detik)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text("Volume ${(clip.volume * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                                androidx.compose.material3.Slider(
                                    value = clip.volume.coerceIn(0f, 1f),
                                    onValueChange = { volume ->
                                        updateScene(scene.index) { current ->
                                            current.copy(audioClips = current.audioClips.map {
                                                if (it.id == clip.id) it.copy(volume = volume) else it
                                            })
                                        }
                                    },
                                    valueRange = 0f..1f,
                                )
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = clip.muted,
                                        onCheckedChange = { muted ->
                                            updateScene(scene.index) { current ->
                                                current.copy(audioClips = current.audioClips.map {
                                                    if (it.id == clip.id) it.copy(muted = muted) else it
                                                })
                                            }
                                        },
                                    )
                                    Text("Bisukan audio")
                                }
                            }
                        }
                    }
                }
            }
            if (audioTimeline.clips.isNotEmpty() || audioTimeline.issues.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Audio Timeline", style = MaterialTheme.typography.titleMedium)
                        if (audioTimeline.isValid && audioTimeline.clips.isNotEmpty()) {
                            AudioTimelinePlaybackButton(
                                clips = audioTimeline.clips,
                                assets = availableAssets,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                "Pemutaran menjadwalkan semua klip pada waktu proyek dan memungkinkan track bertumpuk berbunyi bersamaan. Ini pratinjau audio, belum menyatukan audio dengan video hasil render.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        audioTimeline.clips.forEach { clip ->
                            Text(
                                "${clip.label}: ${formatTimelineTime(clip.timelineStartMillis)} – ${formatTimelineTime(clip.timelineEndMillis)} · volume ${(clip.volume * 100).toInt()}% ${if (clip.muted) "· bisu" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        audioTimeline.issues.forEach { issue ->
                            Text("${issue.code}: ${issue.message}", color = MaterialTheme.colorScheme.error)
                        }
                        if (audioTimeline.isValid) {
                            Text("Penempatan audio valid. Potongan audio dapat dipratinjau; sinkronisasi timeline dan mixing belum tersedia.", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Pemeriksaan sebelum ekspor MP4", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Durasi ${exportPreflight.durationMillis / 1_000L} detik · ${exportPreflight.settings.width} × ${exportPreflight.settings.height} · ${exportPreflight.settings.framesPerSecond} FPS",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        if (exportPreflight.isStructurallyValid) {
                            "Struktur proyek valid untuk tahap persiapan ekspor."
                        } else {
                            "Ada masalah yang harus diperbaiki sebelum proyek dapat diproses."
                        },
                        color = if (exportPreflight.isStructurallyValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                    exportPreflight.errors.forEach { issue ->
                        Text("GAGAL · ${issue.code}: ${issue.message}", color = MaterialTheme.colorScheme.error)
                    }
                    exportPreflight.warnings.forEach { issue ->
                        Text("PERINGATAN · ${issue.message}", style = MaterialTheme.typography.bodySmall)
                    }
                    val exportGlbCount = project.scenes.singleOrNull()?.let { scene ->
                        availableAssets.count {
                            it.id in scene.assetIds &&
                                it.type.equals("MODEL", ignoreCase = true) &&
                                it.filePath.endsWith(".glb", ignoreCase = true)
                        }
                    } ?: 0
                    Text(
                        "Jalur render aktif saat ini: satu adegan dengan tepat satu model GLB. Audio, gambar/video, multi-adegan, dan keyframe proyek belum masuk ke hasil MP4.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = { viewModel.exportSingleGlb(project) },
                        enabled = !exportBusy && exportPreflight.isStructurallyValid &&
                            project.scenes.size == 1 && exportGlbCount == 1,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (exportBusy) "Merender MP4..." else "Ekspor MP4 (GLB)")
                    }
                    if (exportBusy) {
                        val fraction = exportProgress?.fraction ?: 0f
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            exportProgress?.let { "Frame ${it.completedFrames} / ${it.totalFrames}" }
                                ?: "Menyiapkan encoder dan renderer...",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedButton(
                            onClick = viewModel::cancelExport,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Batalkan ekspor") }
                    }
                    if (project.scenes.size != 1 || exportGlbCount != 1) {
                        Text(
                            "Untuk mengaktifkan ekspor, siapkan satu adegan dan pilih tepat satu file GLB pada adegan tersebut.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }
        }
        if (savedProjects.isNotEmpty()) {
            Text("Proyek tersimpan", style = MaterialTheme.typography.titleLarge)
            savedProjects.forEach { saved ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(saved.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Diperbarui: ${DateFormat.getDateTimeInstance().format(Date(saved.updatedAt))}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                runCatching { VideoProjectCodec.decode(saved.draftJson) }
                                    .onSuccess {
                                        draft = it
                                        prompt = it.sourcePrompt
                                        aspectRatio = it.aspectRatio
                                        viewModel.loadTreatment(it.aiTreatment)
                                        error = null
                                    }
                                    .onFailure { error = "Data proyek tidak dapat dibuka: ${it.message}" }
                            }) { Text("Buka") }
                            OutlinedButton(onClick = { viewModel.deleteProject(saved.id) }) {
                                Text("Hapus")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatTimelineTime(milliseconds: Long): String {
    val totalSeconds = milliseconds / 1_000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    val millis = milliseconds % 1_000L
    return "%02d:%02d.%03d".format(minutes, seconds, millis)
}
