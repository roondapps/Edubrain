package com.edubrain.mobile.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import com.edubrain.mobile.video.SceneAnimationPlan
import com.edubrain.mobile.video.SceneRuntimeStateEvaluator
import kotlin.math.roundToLong
import kotlinx.coroutines.delay

/**
 * Lightweight 2D transform preview for scene keyframes.
 * This is an authoring preview, not a 3D renderer or video exporter.
 */
@Composable
fun SceneAnimationPreview(
    plan: SceneAnimationPlan,
    sceneIndex: Int,
    sceneStartMillis: Long,
    durationSeconds: Int,
    modifier: Modifier = Modifier,
) {
    var localTimeSeconds by remember(sceneIndex, plan) { mutableFloatStateOf(0f) }
    var isPlaying by remember(sceneIndex, plan) { mutableStateOf(false) }
    val duration = durationSeconds.coerceAtLeast(1)
    LaunchedEffect(isPlaying, duration, sceneIndex, plan) {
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
    val target = remember(plan, globalTime, sceneIndex) {
        SceneRuntimeStateEvaluator().evaluate(plan, globalTime)
            .firstOrNull { it.sceneIndex == sceneIndex }
    }
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val surface = MaterialTheme.colorScheme.surfaceVariant

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Pratinjau gerak 2D", style = MaterialTheme.typography.labelLarge)
        Text(
            "Geser waktu untuk melihat transformasi keyframe. Ini belum merupakan render 3D.",
            style = MaterialTheme.typography.bodySmall,
        )
        Canvas(
            modifier = Modifier.fillMaxWidth().height(180.dp),
        ) {
            drawRect(surface)
            val spacing = 24.dp.toPx()
            var x = 0f
            while (x <= size.width) {
                drawLine(
                    color = primary.copy(alpha = 0.10f),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 1f,
                )
                x += spacing
            }
            var y = 0f
            while (y <= size.height) {
                drawLine(
                    color = primary.copy(alpha = 0.10f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f,
                )
                y += spacing
            }
            val state = target
            if (state != null) {
                val center = Offset(
                    x = size.width / 2f + (state.positionX * 10.0).toFloat(),
                    y = size.height / 2f + (state.positionY * 10.0).toFloat(),
                )
                val sx = state.scaleX.toFloat().coerceIn(0.1f, 4f)
                val sy = state.scaleY.toFloat().coerceIn(0.1f, 4f)
                withTransform({
                    rotate(state.rotationZ.toFloat(), pivot = center)
                    scale(sx, sy, pivot = center)
                }) {
                    drawRoundRect(
                        color = primary.copy(alpha = state.opacity.toFloat().coerceIn(0f, 1f)),
                        topLeft = Offset(center.x - 30f, center.y - 12f),
                        size = androidx.compose.ui.geometry.Size(60f, 72f),
                        cornerRadius = CornerRadius(12f, 12f),
                    )
                    drawCircle(
                        color = secondary.copy(alpha = state.opacity.toFloat().coerceIn(0f, 1f)),
                        radius = 17f,
                        center = Offset(center.x, center.y - 29f),
                    )
                }
            } else {
                drawCircle(
                    color = primary,
                    radius = 5f,
                    center = Offset(size.width / 2f, size.height / 2f),
                )
            }
        }
        androidx.compose.foundation.layout.Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    if (localTimeSeconds >= duration.toFloat()) localTimeSeconds = 0f
                    isPlaying = !isPlaying
                },
            ) { Text(if (isPlaying) "Jeda" else "Putar") }
            OutlinedButton(
                onClick = {
                    isPlaying = false
                    localTimeSeconds = 0f
                },
            ) { Text("Awal") }
        }
        Slider(
            value = localTimeSeconds.coerceIn(0f, duration.toFloat()),
            onValueChange = { isPlaying = false; localTimeSeconds = it },
            valueRange = 0f..duration.toFloat(),
        )
        Text(
            "Waktu adegan: %.2f / %d detik".format(localTimeSeconds, duration),
            style = MaterialTheme.typography.bodySmall,
        )
        if (target != null) {
            Text(
                "Target: ${target.targetName} · X ${"%.2f".format(target.positionX)} · Y ${"%.2f".format(target.positionY)} · Rotasi Z ${"%.1f".format(target.rotationZ)}° · Skala ${"%.2f".format(target.scaleX)}",
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            Text("Belum ada keyframe untuk target adegan ini.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
