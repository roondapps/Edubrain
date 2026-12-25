package com.edubrain.mobile.ui.components

import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

private class AudioPreviewController {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var stopTask: Runnable? = null

    fun play(
        filePath: String,
        sourceStartMillis: Long,
        sourceEndMillis: Long,
        volume: Float,
        muted: Boolean,
        onState: (Boolean, String?) -> Unit,
    ) {
        stop()
        try {
            val next = MediaPlayer()
            player = next
            next.setDataSource(filePath)
            next.setOnPreparedListener { prepared ->
                val duration = prepared.duration.toLong().coerceAtLeast(0L)
                val start = sourceStartMillis.coerceIn(0L, duration)
                val end = sourceEndMillis.coerceIn(0L, duration)
                if (end <= start) {
                    stop()
                    onState(false, "Rentang audio berada di luar durasi file.")
                    return@setOnPreparedListener
                }
                prepared.seekTo(start.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                val gain = if (muted) 0f else volume.coerceIn(0f, 1f)
                prepared.setVolume(gain, gain)
                prepared.start()
                onState(true, null)
                val task = Runnable {
                    if (player === prepared) {
                        stop()
                        onState(false, null)
                    }
                }
                stopTask = task
                handler.postDelayed(task, end - start)
            }
            next.setOnCompletionListener {
                if (player === it) {
                    stop()
                    onState(false, null)
                }
            }
            next.setOnErrorListener { _, what, extra ->
                stop()
                onState(false, "Gagal memutar audio (kode $what/$extra).")
                true
            }
            next.prepareAsync()
        } catch (error: Exception) {
            stop()
            onState(false, error.message ?: "File audio tidak dapat dibuka.")
        }
    }

    fun stop() {
        stopTask?.let(handler::removeCallbacks)
        stopTask = null
        player?.let { active ->
            runCatching { if (active.isPlaying) active.stop() }
            runCatching { active.reset() }
            runCatching { active.release() }
        }
        player = null
    }

    fun release() = stop()
}

@Composable
fun AudioClipPreviewButton(
    filePath: String,
    sourceStartMillis: Long,
    sourceEndMillis: Long,
    volume: Float,
    muted: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val controller = remember(context) { AudioPreviewController() }
    var isPlaying by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    DisposableEffect(controller) {
        onDispose { controller.release() }
    }

    Button(
        onClick = {
            if (isPlaying) {
                controller.stop()
                isPlaying = false
                message = null
            } else if (filePath.isBlank()) {
                message = "File audio belum tersedia."
            } else {
                message = "Menyiapkan audio..."
                controller.play(
                    filePath = filePath,
                    sourceStartMillis = sourceStartMillis,
                    sourceEndMillis = sourceEndMillis,
                    volume = volume,
                    muted = muted,
                ) { playing, error ->
                    isPlaying = playing
                    message = error
                }
            }
        },
        enabled = filePath.isNotBlank(),
        modifier = modifier,
    ) {
        Text(if (isPlaying) "Hentikan audio" else "Dengarkan potongan audio")
    }
    message?.let { Text(it) }
}
