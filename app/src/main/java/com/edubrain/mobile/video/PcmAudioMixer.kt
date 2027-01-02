package com.edubrain.mobile.video

import kotlin.math.ceil
import kotlin.math.floor

/** Random-access decoded PCM source normalized to Float samples in [-1, 1]. */
interface PcmAudioSource {
    val sampleRate: Int
    val channelCount: Int
    fun readFrames(startFrame: Long, frameCount: Int, destination: FloatArray): Int
}

data class PcmMixFormat(
    val sampleRate: Int = 48_000,
    val channelCount: Int = 2,
) {
    init {
        require(sampleRate in 8_000..192_000) { "Sample rate harus 8 kHz sampai 192 kHz." }
        require(channelCount in 1..2) { "Mixer mendukung mono atau stereo." }
    }
}

/**
 * Mixes overlapping timeline clips into bounded PCM chunks.
 * Sources must already be decoded/resampled to [format]. This class applies
 * source trims, timeline placement, mute, volume, linear fades and clipping.
 */
class PcmAudioMixer(
    private val plan: AudioTimelinePlan,
    private val sources: Map<String, PcmAudioSource>,
    val format: PcmMixFormat = PcmMixFormat(),
    private val maxChunkFrames: Int = DEFAULT_MAX_CHUNK_FRAMES,
) {
    init {
        require(plan.isValid) { "Timeline audio memiliki kesalahan dan tidak dapat dicampur." }
        require(maxChunkFrames in 1..MAX_CHUNK_FRAMES) {
            "Ukuran chunk harus 1 sampai " + MAX_CHUNK_FRAMES + " frame."
        }
        plan.clips.filterNot { it.muted }.forEach { clip ->
            val source = sources[clip.assetId]
                ?: throw IllegalArgumentException("Sumber PCM untuk aset " + clip.assetId + " tidak tersedia.")
            require(source.sampleRate == format.sampleRate) {
                "Sample rate aset " + clip.assetId + " belum dikonversi ke " + format.sampleRate + " Hz."
            }
            require(source.channelCount in 1..2) {
                "Aset " + clip.assetId + " harus mono atau stereo."
            }
        }
    }

    fun mixChunk(outputStartFrame: Long, frameCount: Int, destination: FloatArray) {
        require(outputStartFrame >= 0L) { "Posisi awal chunk tidak boleh negatif." }
        require(frameCount in 1..maxChunkFrames) { "Ukuran chunk di luar batas." }
        require(destination.size == frameCount * format.channelCount) {
            "Ukuran buffer PCM tidak sesuai dengan format keluaran."
        }
        destination.fill(0f)

        val outputEndFrame = outputStartFrame + frameCount
        plan.clips.asSequence()
            .filterNot { it.muted || it.volume <= 0f }
            .forEach { clip ->
                val source = sources.getValue(clip.assetId)
                val clipStartFrame = millisToFrames(clip.timelineStartMillis)
                val clipEndFrame = millisToFramesCeil(clip.timelineEndMillis)
                val overlapStart = maxOf(outputStartFrame, clipStartFrame)
                val overlapEnd = minOf(outputEndFrame, clipEndFrame)
                if (overlapEnd <= overlapStart) return@forEach

                val overlapFrames = (overlapEnd - overlapStart).toInt()
                val clipFrameOffset = overlapStart - clipStartFrame
                val sourceStartFrame = millisToFrames(clip.sourceStartMillis) + clipFrameOffset
                val sourceChannels = source.channelCount
                val decoded = FloatArray(overlapFrames * sourceChannels)
                val decodedFrames = source.readFrames(sourceStartFrame, overlapFrames, decoded)
                    .coerceIn(0, overlapFrames)
                if (decodedFrames == 0) return@forEach

                val clipLengthFrames = (clipEndFrame - clipStartFrame).coerceAtLeast(1L)
                val fadeInFrames = millisToFrames(clip.fadeInMillis)
                val fadeOutFrames = millisToFrames(clip.fadeOutMillis)
                val outputOffset = (overlapStart - outputStartFrame).toInt() * format.channelCount

                for (frame in 0 until decodedFrames) {
                    val clipPosition = clipFrameOffset + frame
                    val fadeInGain = if (fadeInFrames <= 0L) 1f else {
                        ((clipPosition + 1L).toFloat() / fadeInFrames.toFloat()).coerceIn(0f, 1f)
                    }
                    val fadeOutStart = clipLengthFrames - fadeOutFrames
                    val fadeOutGain = if (fadeOutFrames <= 0L || clipPosition < fadeOutStart) 1f else {
                        ((clipLengthFrames - clipPosition).toFloat() / fadeOutFrames.toFloat())
                            .coerceIn(0f, 1f)
                    }
                    val gain = clip.volume * minOf(fadeInGain, fadeOutGain)
                    val sourceOffset = frame * sourceChannels
                    val targetOffset = outputOffset + frame * format.channelCount
                    if (sourceChannels == format.channelCount) {
                        for (channel in 0 until format.channelCount) {
                            destination[targetOffset + channel] += decoded[sourceOffset + channel] * gain
                        }
                    } else if (sourceChannels == 1 && format.channelCount == 2) {
                        val sample = decoded[sourceOffset] * gain
                        destination[targetOffset] += sample
                        destination[targetOffset + 1] += sample
                    } else {
                        val sample = (decoded[sourceOffset] + decoded[sourceOffset + 1]) * 0.5f * gain
                        destination[targetOffset] += sample
                    }
                }
            }

        for (index in destination.indices) {
            destination[index] = destination[index].coerceIn(-1f, 1f)
        }
    }

    fun toPcm16(samples: FloatArray): ShortArray = ShortArray(samples.size) { index ->
        val normalized = samples[index].coerceIn(-1f, 1f)
        (normalized * if (normalized < 0f) 32768f else 32767f).toInt().toShort()
    }

    private fun millisToFrames(milliseconds: Long): Long =
        floor(milliseconds.toDouble() * format.sampleRate / MILLIS_PER_SECOND).toLong()

    private fun millisToFramesCeil(milliseconds: Long): Long =
        ceil(milliseconds.toDouble() * format.sampleRate / MILLIS_PER_SECOND).toLong()

    companion object {
        const val DEFAULT_MAX_CHUNK_FRAMES = 8_192
        private const val MAX_CHUNK_FRAMES = 65_536
        private const val MILLIS_PER_SECOND = 1_000.0
    }
}
