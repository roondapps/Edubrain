package com.edubrain.mobile.ui.components

import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import com.edubrain.mobile.database.AssetEntity
import com.edubrain.mobile.video.AudioTimelineClip
import kotlin.math.max

private class AudioTimelinePlaybackController {
    private data class ActivePlayer(
        val clipId: String,
        val player: MediaPlayer,
        var startTask: Runnable? = null,
        var stopTask: Runnable? = null,
        var released: Boolean = false,
    )

    private val handler = Handler(Looper.getMainLooper())
    private val active = mutableListOf<ActivePlayer>()
    private var startedAtElapsedRealtime = 0L
    private var onStateChanged: ((Boolean, String?) -> Unit)? = null

    fun play(
        clips: List<AudioTimelineClip>,
        assets: List<AssetEntity>,
        onState: (Boolean, String?) -> Unit,
    ) {
        stop()
        if (clips.isEmpty()) {
            onState(false, "Tidak ada klip audio yang dapat diputar.")
            return
        }
        startedAtElapsedRealtime = SystemClock.elapsedRealtime()
        onStateChanged = onState
        val assetsById = assets.associateBy { it.id }

        clips.filterNot { it.muted && it.volume == 0f }.forEach { clip ->
            val asset = assetsById[clip.assetId]
            if (asset == null || asset.filePath.isBlank()) {
                onState(false, "File audio " + clip.label + " tidak ditemukan.")
                return@forEach
            }
            try {
                val player = MediaPlayer()
                val entry = ActivePlayer(clip.id, player)
                active += entry
                player.setDataSource(asset.filePath)
                player.setOnPreparedListener { prepared ->
                    if (entry.released || entry !in active) return@setOnPreparedListener
                    val elapsed = SystemClock.elapsedRealtime() - startedAtElapsedRealtime
                    val untilEnd = clip.timelineEndMillis - elapsed
                    if (untilEnd <= 0L) {
                        release(entry)
                        finishIfIdle()
                        return@setOnPreparedListener
                    }
                    val elapsedInClip = max(0L, elapsed - clip.timelineStartMillis)
                    val sourcePosition = clip.sourceStartMillis + elapsedInClip
                    prepared.seekTo(sourcePosition.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                    val gain = if (clip.muted) 0f else clip.volume.coerceIn(0f, 1f)
                    prepared.setVolume(gain, gain)
                    val delayToStart = max(0L, clip.timelineStartMillis - elapsed)
                    val start = Runnable {
                        if (!entry.released && entry in active) {
                            runCatching { prepared.start() }
                                .onSuccess {
                                    onStateChanged?.invoke(true, null)
                                }
                                .onFailure {
                                    release(entry)
                                    onStateChanged?.invoke(false, it.message ?: "Audio gagal dimulai.")
                                    finishIfIdle()
                                }
                        }
                    }
                    entry.startTask = start
                    handler.postDelayed(start, delayToStart)
                    val stop = Runnable {
                        if (!entry.released) {
                            release(entry)
                            finishIfIdle()
                        }
                    }
                    entry.stopTask = stop
                    handler.postDelayed(stop, delayToStart + untilEnd)
                }
                player.setOnCompletionListener {
                    release(entry)
                    finishIfIdle()
                }
                player.setOnErrorListener { _, what, extra ->
                    release(entry)
                    onStateChanged?.invoke(false, "Klip " + clip.label + " gagal diputar (" + what + "/" + extra + ").")
                    finishIfIdle()
                    true
                }
                player.prepareAsync()
            } catch (error: Exception) {
                onState(false, "Klip " + clip.label + ": " + (error.message ?: "file tidak dapat dibuka."))
            }
        }
        if (active.isEmpty()) onState(false, "Tidak ada file audio yang berhasil disiapkan.")
    }

    private fun release(entry: ActivePlayer) {
        if (entry.released) return
        entry.released = true
        entry.startTask?.let(handler::removeCallbacks)
        entry.stopTask?.let(handler::removeCallbacks)
        runCatching { if (entry.player.isPlaying) entry.player.stop() }
        runCatching { entry.player.reset() }
        runCatching { entry.player.release() }
        active.remove(entry)
    }

    private fun finishIfIdle() {
        if (active.isEmpty()) {
            onStateChanged?.invoke(false, null)
            onStateChanged = null
        }
    }

    fun stop() {
        active.toList().forEach(::release)
        onStateChanged?.invoke(false, null)
        onStateChanged = null
    }

    fun release() = stop()
}

@Composable
fun AudioTimelinePlaybackButton(
    clips: List<AudioTimelineClip>,
    assets: List<AssetEntity>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val controller = remember(context) { AudioTimelinePlaybackController() }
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
                message = "Pemutaran audio dihentikan."
            } else {
                message = "Menyiapkan semua track audio..."
                controller.play(clips, assets) { playing, error ->
                    isPlaying = playing
                    message = error ?: if (playing) "Audio timeline sedang diputar." else "Pemutaran audio selesai."
                }
            }
        },
        enabled = clips.isNotEmpty(),
        modifier = modifier,
    ) {
        Text(if (isPlaying) "Hentikan audio timeline" else "Putar semua track audio")
    }
    message?.let { Text(it) }
}
