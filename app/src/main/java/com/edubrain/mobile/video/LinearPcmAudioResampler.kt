package com.edubrain.mobile.video

import kotlin.math.ceil
import kotlin.math.floor

/** A PCM source that can report its exact decoded frame count. */
interface SizedPcmAudioSource : PcmAudioSource {
    val frameCount: Long
}

/**
 * Random-access linear sample-rate converter.
 *
 * The wrapper exposes output-rate frames while reading bounded ranges from the
 * original source. It does not retain the decoded track in memory.
 */
class LinearPcmAudioResampler(
    private val source: SizedPcmAudioSource,
    override val sampleRate: Int,
    private val maxInputChunkFrames: Int = DEFAULT_MAX_INPUT_CHUNK_FRAMES,
) : SizedPcmAudioSource {
    override val channelCount: Int = source.channelCount
    override val frameCount: Long

    init {
        require(sampleRate in MIN_SAMPLE_RATE..MAX_SAMPLE_RATE) {
            "Sample rate keluaran harus 8 kHz sampai 192 kHz."
        }
        require(source.sampleRate in MIN_SAMPLE_RATE..MAX_SAMPLE_RATE) {
            "Sample rate sumber harus 8 kHz sampai 192 kHz."
        }
        require(source.channelCount in 1..2) { "Resampler mendukung mono atau stereo." }
        require(source.frameCount >= 0L) { "Jumlah frame sumber tidak boleh negatif." }
        require(maxInputChunkFrames in 2..MAX_INPUT_CHUNK_FRAMES) {
            "Batas chunk input harus 2 sampai $MAX_INPUT_CHUNK_FRAMES frame."
        }
        frameCount = if (source.frameCount == 0L) 0L else
            ceil(source.frameCount.toDouble() * sampleRate / source.sampleRate).toLong()
    }

    override fun readFrames(startFrame: Long, frameCount: Int, destination: FloatArray): Int {
        require(startFrame >= 0L) { "Frame awal tidak boleh negatif." }
        require(frameCount >= 0) { "Jumlah frame tidak boleh negatif." }
        require(destination.size.toLong() >= frameCount.toLong() * channelCount) {
            "Buffer tujuan terlalu kecil."
        }
        if (frameCount == 0 || startFrame >= this.frameCount) return 0

        val availableOutputFrames = (this.frameCount - startFrame)
            .coerceAtMost(frameCount.toLong()).toInt()
        val firstSourcePosition = startFrame.toDouble() * source.sampleRate / sampleRate
        val lastOutputFrame = startFrame + availableOutputFrames - 1L
        val lastSourcePosition = lastOutputFrame.toDouble() * source.sampleRate / sampleRate
        val firstSourceFrame = floor(firstSourcePosition).toLong()
        val lastSourceFrame = floor(lastSourcePosition).toLong().coerceAtMost(source.frameCount - 1L)
        val inputFrameCount = (lastSourceFrame - firstSourceFrame + 1L).toInt()
        require(inputFrameCount <= maxInputChunkFrames) {
            "Permintaan resampling terlalu besar; baca dalam chunk lebih kecil."
        }

        val input = FloatArray(inputFrameCount * channelCount)
        val framesRead = source.readFrames(firstSourceFrame, inputFrameCount, input)
        if (framesRead <= 0) return 0

        for (outputIndex in 0 until availableOutputFrames) {
            val outputFrame = startFrame + outputIndex
            val sourcePosition = outputFrame.toDouble() * source.sampleRate / sampleRate
            val leftFrame = floor(sourcePosition).toLong().coerceAtMost(source.frameCount - 1L)
            val rightFrame = (leftFrame + 1L).coerceAtMost(source.frameCount - 1L)
            val leftOffset = (leftFrame - firstSourceFrame).toInt().coerceIn(0, framesRead - 1)
            val rightOffset = (rightFrame - firstSourceFrame).toInt().coerceIn(0, framesRead - 1)
            val fraction = (sourcePosition - floor(sourcePosition)).toFloat().coerceIn(0f, 1f)

            for (channel in 0 until channelCount) {
                val left = input[leftOffset * channelCount + channel]
                val right = input[rightOffset * channelCount + channel]
                destination[outputIndex * channelCount + channel] =
                    left + (right - left) * fraction
            }
        }
        return availableOutputFrames
    }

    private companion object {
        const val MIN_SAMPLE_RATE = 8_000
        const val MAX_SAMPLE_RATE = 192_000
        const val DEFAULT_MAX_INPUT_CHUNK_FRAMES = 16_384
        const val MAX_INPUT_CHUNK_FRAMES = 65_536
    }
}
