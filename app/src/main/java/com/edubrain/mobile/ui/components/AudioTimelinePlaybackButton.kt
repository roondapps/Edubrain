package com.edubrain.mobile.ui.components

import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.edubrain.mobile.database.AssetEntity
import com.edubrain.mobile.video.AudioTimelineClip
import kotlin.math.max

private class AudioTimelinePlaybackController {
    private data class ActivePlayer(
        val clip: AudioTimelineClip,
        val player: MediaPlayer,
        var startTask: Runnable? = null,
        var stopTask: Runnable? = null,
        var released: Boolean = false,
    )

    private val handler = Handler(Looper.getMainLooper())
    private val active = mutableListOf<ActivePlayer>()
    private var clips: List<AudioTimelineClip> = emptyList()
    private var assetsById: Map<String, AssetEntity> = emptyMap()
    private var durationMillis = 0L
    private var startedAtElapsedRealtime = 0L
    private var pausedPositionMillis = 0L
    private var playing = false
    private var onStateChanged: ((Boolean, String?, Long) -> Unit)? = null

    private val ticker = object : Runnable {
        override fun run() {
            if (!playing) return
            val position = currentPosition()
            active.toList().forEach { entry ->
                if (!entry.released && entry.player.isPlaying) {
                    val gain = effectiveGain(entry.clip, position)
                    runCatching { entry.player.setVolume(gain, gain) }
                }
            }
            onStateChanged?.invoke(true, null, position)
            if (position >= durationMillis) {
                stop()
            } else {
                handler.postDelayed(this, 50L)
            }
        }
    }

    fun play(
        nextClips: List<AudioTimelineClip>,
        assets: List<AssetEntity>,
        onState: (Boolean, String?, Long) -> Unit,
    ) {
        clips = nextClips
        assetsById = assets.associateBy { it.id }
        durationMillis = clips.maxOfOrNull { it.timelineEndMillis } ?: 0L
        onStateChanged = onState
        playFrom(0L)
    }

    private fun playFrom(requestedPosition: Long) {
        releasePlayers()
        handler.removeCallbacks(ticker)
        if (clips.isEmpty() || durationMillis <= 0L) {
            playing = false
            onStateChanged?.invoke(false, "Tidak ada klip audio yang dapat diputar.", 0L)
            return
        }
        val position = requestedPosition.coerceIn(0L, durationMillis)
        if (position >= durationMillis) {
            pausedPositionMillis = 0L
            playing = false
            onStateChanged?.invoke(false, null, 0L)
            return
        }
        pausedPositionMillis = position
        startedAtElapsedRealtime = SystemClock.elapsedRealtime() - position
        playing = true
        onStateChanged?.invoke(true, null, position)

        clips.filter { !it.muted && it.volume > 0f && it.timelineEndMillis > position }.forEach { clip ->
            val asset = assetsById[clip.assetId]
            if (asset == null || asset.filePath.isBlank()) {
                onStateChanged?.invoke(true, "File audio ${clip.label} tidak ditemukan.", position)
                return@forEach
            }
            try {
                val player = MediaPlayer()
                val entry = ActivePlayer(clip, player)
                active += entry
                player.setDataSource(asset.filePath)
                player.setOnPreparedListener { prepared ->
                    if (entry.released || entry !in active || !playing) return@setOnPreparedListener
                    val elapsed = currentPosition()
                    val untilEnd = clip.timelineEndMillis - elapsed
                    if (untilEnd <= 0L) {
                        release(entry)
                        finishIfIdle()
                        return@setOnPreparedListener
                    }
                    val elapsedInClip = max(0L, elapsed - clip.timelineStartMillis)
                    val sourcePosition = clip.sourceStartMillis + elapsedInClip
                    prepared.seekTo(sourcePosition.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                    val gain = effectiveGain(clip, elapsed)
                    prepared.setVolume(gain, gain)
                    val delayToStart = max(0L, clip.timelineStartMillis - elapsed)
                    val start = Runnable {
                        if (!entry.released && entry in active && playing) {
                            runCatching { prepared.start() }
                                .onFailure {
                                    release(entry)
                                    onStateChanged?.invoke(playing, it.message ?: "Audio gagal dimulai.", currentPosition())
                                    finishIfIdle()
                                }
                        }
                    }
                    entry.startTask = start
                    handler.postDelayed(start, delayToStart)
                    val stopTask = Runnable {
                        if (!entry.released) {
                            release(entry)
                            finishIfIdle()
                        }
                    }
                    entry.stopTask = stopTask
                    handler.postDelayed(stopTask, delayToStart + untilEnd)
                }
                player.setOnCompletionListener {
                    release(entry)
                    finishIfIdle()
                }
                player.setOnErrorListener { _, what, extra ->
                    release(entry)
                    onStateChanged?.invoke(playing, "Klip ${clip.label} gagal diputar (${what}/${extra}).", currentPosition())
                    finishIfIdle()
                    true
                }
                player.prepareAsync()
            } catch (error: Exception) {
                onStateChanged?.invoke(true, "Klip ${clip.label}: ${error.message ?: "file tidak dapat dibuka."}", currentPosition())
            }
        }
        handler.postDelayed(ticker, 50L)
    }

    fun pause() {
        if (!playing) return
        pausedPositionMillis = currentPosition()
        playing = false
        handler.removeCallbacks(ticker)
        releasePlayers()
        onStateChanged?.invoke(false, null, pausedPositionMillis)
    }

    fun resume() {
        if (playing || clips.isEmpty()) return
        playFrom(pausedPositionMillis)
    }

    fun seekTo(positionMillis: Long) {
        val wasPlaying = playing
        pausedPositionMillis = positionMillis.coerceIn(0L, durationMillis)
        if (wasPlaying) playFrom(pausedPositionMillis)
        else onStateChanged?.invoke(false, null, pausedPositionMillis)
    }

    private fun effectiveGain(clip: AudioTimelineClip, projectPositionMillis: Long): Float {
        val clipPosition = projectPositionMillis - clip.timelineStartMillis
        if (clipPosition < 0L || clipPosition >= clip.durationMillis) return 0f
        var envelope = 1f
        if (clip.fadeInMillis > 0L) {
            envelope = minOf(envelope, clipPosition.toFloat() / clip.fadeInMillis.toFloat())
        }
        val remaining = clip.durationMillis - clipPosition
        if (clip.fadeOutMillis > 0L) {
            envelope = minOf(envelope, remaining.toFloat() / clip.fadeOutMillis.toFloat())
        }
        return (clip.volume.coerceIn(0f, 1f) * envelope.coerceIn(0f, 1f))
    }

    private fun currentPosition(): Long =
        (SystemClock.elapsedRealtime() - startedAtElapsedRealtime).coerceIn(0L, durationMillis)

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

    private fun releasePlayers() {
        active.toList().forEach(::release)
    }

    private fun finishIfIdle() {
        if (active.isEmpty() && playing && currentPosition() >= durationMillis) stop()
    }

    fun stop() {
        playing = false
        handler.removeCallbacks(ticker)
        releasePlayers()
        pausedPositionMillis = 0L
        onStateChanged?.invoke(false, null, 0L)
    }

    fun release() {
        stop()
        onStateChanged = null
    }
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
    var positionMillis by remember { mutableFloatStateOf(0f) }
    var scrubPositionMillis by remember { mutableFloatStateOf(0f) }
    var isScrubbing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val durationMillis = clips.maxOfOrNull { it.timelineEndMillis }?.coerceAtLeast(1L) ?: 1L

    DisposableEffect(controller) {
        onDispose { controller.release() }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                if (isPlaying) controller.pause()
                else if (positionMillis > 0f) controller.resume()
                else controller.play(clips, assets) { playing, error, position ->
                    isPlaying = playing
                    positionMillis = position.toFloat()
                    if (!isScrubbing) scrubPositionMillis = position.toFloat()
                    message = error ?: if (playing) "Audio timeline sedang diputar." else "Audio dijeda atau selesai."
                }
            },
            enabled = clips.isNotEmpty(),
            modifier = modifier.weight(1f),
        ) {
            Text(if (isPlaying) "Jeda audio" else if (positionMillis > 0f) "Lanjutkan audio" else "Putar semua track")
        }
        OutlinedButton(
            onClick = { controller.stop() },
            enabled = isPlaying || positionMillis > 0f,
        ) { Text("Stop") }
    }
    Slider(
        value = (if (isScrubbing) scrubPositionMillis else positionMillis).coerceIn(0f, durationMillis.toFloat()),
        onValueChange = {
            isScrubbing = true
            scrubPositionMillis = it
        },
        onValueChangeFinished = {
            controller.seekTo(scrubPositionMillis.toLong())
            positionMillis = scrubPositionMillis
            isScrubbing = false
        },
        valueRange = 0f..durationMillis.toFloat(),
        enabled = clips.isNotEmpty(),
    )
    Text("Posisi ${(positionMillis / 1_000f).toInt()} dtk / ${(durationMillis / 1_000L)} dtk")
    message?.let { Text(it) }
}
