package com.edubrain.mobile.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.edubrain.mobile.video.AnimatedTargetState
import com.edubrain.mobile.video.SceneAnimationPlan
import com.edubrain.mobile.video.SceneRuntimeStateEvaluator
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

/** Plays scene keyframes against an imported local GLB model in Filament. */
@Composable
fun Scene3DAnimationPreview(
    filePath: String,
    targetId: String,
    targetName: String,
    plan: SceneAnimationPlan,
    sceneIndex: Int,
    sceneStartMillis: Long,
    durationSeconds: Int,
    modifier: Modifier = Modifier,
) {
    var localTimeSeconds by remember(sceneIndex, plan, targetId) { mutableFloatStateOf(0f) }
    var isPlaying by remember(sceneIndex, plan, targetId) { mutableStateOf(false) }
    var clipIndexText by remember(filePath) { mutableStateOf("0") }
    var availableClips by remember(filePath) { mutableStateOf(emptyList<GlbAnimationClipInfo>()) }
    val clipIndex = clipIndexText.toIntOrNull()?.coerceAtLeast(0) ?: 0
    val selectedClip = availableClips.firstOrNull { it.index == clipIndex }
    val duration = durationSeconds.coerceAtLeast(1)

    LaunchedEffect(isPlaying, duration, sceneIndex, plan, targetId) {
        while (isPlaying) {
            delay(33L)
            val next = localTimeSeconds + 0.033f
            if (next >= duration.toFloat()) {
                localTimeSeconds = duration.toFloat()
                isPlaying = false
            } else {
                localTimeSeconds = next
            }
        }
    }

    val globalTime = sceneStartMillis + (localTimeSeconds * 1_000f).roundToLong()
    val evaluated = remember(plan, globalTime, sceneIndex, targetId) {
        SceneRuntimeStateEvaluator().evaluate(plan, globalTime)
            .firstOrNull { it.sceneIndex == sceneIndex && it.targetId == targetId }
    }
    val state = evaluated ?: AnimatedTargetState(
        targetId = targetId,
        targetName = targetName,
        sceneIndex = sceneIndex,
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Pratinjau animasi 3D · $targetName", style = MaterialTheme.typography.labelLarge)
        Text(
            "Model GLB dirender langsung oleh Filament. Geser waktu atau putar adegan untuk melihat keyframe dan klip tulang bawaan model.",
            style = MaterialTheme.typography.bodySmall,
        )
        FilamentGlbPreview(
            filePath = filePath,
            animatedState = state,
            animationClipIndex = clipIndex,
            animationTimeSeconds = localTimeSeconds,
            playGlbAnimation = isPlaying,
            onAnimationClipsChanged = { clips -> availableClips = clips },
            modifier = Modifier.fillMaxWidth().height(260.dp),
        )

        if (availableClips.isEmpty()) {
            Text(
                "Belum ada klip animasi tulang yang terdeteksi. Keyframe transformasi tetap dapat digunakan.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = clipIndexText,
                onValueChange = { value ->
                    if (value.isEmpty() || value.all(Char::isDigit)) clipIndexText = value
                },
                label = { Text("Indeks animasi GLB manual (mulai dari 0)") },
                supportingText = { Text("Mode manual hanya digunakan jika daftar klip belum tersedia.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Text(
                "Pilih klip animasi (${availableClips.size} terdeteksi)",
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                selectedClip?.let { "Terpilih: ${it.name} · %.2f detik".format(it.durationSeconds) }
                    ?: "Indeks $clipIndex tidak tersedia pada model ini.",
                style = MaterialTheme.typography.bodySmall,
            )
            availableClips.forEach { clip ->
                if (clip.index == clipIndex) {
                    Button(
                        onClick = { clipIndexText = clip.index.toString() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("${clip.index}: ${clip.name} · %.2f detik".format(clip.durationSeconds))
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            clipIndexText = clip.index.toString()
                            localTimeSeconds = 0f
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("${clip.index}: ${clip.name} · %.2f detik".format(clip.durationSeconds))
                    }
                }
            }
        }

        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (localTimeSeconds >= duration.toFloat()) localTimeSeconds = 0f
                isPlaying = !isPlaying
            }) { Text(if (isPlaying) "Jeda 3D" else "Putar 3D") }
            OutlinedButton(onClick = {
                isPlaying = false
                localTimeSeconds = 0f
            }) { Text("Awal") }
        }
        Slider(
            value = localTimeSeconds.coerceIn(0f, duration.toFloat()),
            onValueChange = { isPlaying = false; localTimeSeconds = it },
            valueRange = 0f..duration.toFloat(),
        )
        Text(
            "Waktu 3D: %.2f / %d detik · X %.2f · Y %.2f · Z %.2f".format(
                localTimeSeconds, duration, state.positionX, state.positionY, state.positionZ,
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
