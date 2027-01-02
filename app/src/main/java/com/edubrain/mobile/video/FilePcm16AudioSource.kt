package com.edubrain.mobile.video

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile

/**
 * Random-access reader for little-endian signed PCM16 files produced by the
 * audio decode stage. The file is not loaded into memory.
 */
class FilePcm16AudioSource(
    file: File,
    override val sampleRate: Int,
    override val channelCount: Int,
) : SizedPcmAudioSource, Closeable {
    private val input = RandomAccessFile(file, "r")
    private val bytesPerFrame: Int
    override val frameCount: Long

    init {
        require(sampleRate in 8_000..192_000) { "Sample rate harus 8 kHz sampai 192 kHz." }
        require(channelCount in 1..2) { "Sumber PCM mendukung mono atau stereo." }
        bytesPerFrame = channelCount * BYTES_PER_SAMPLE
        require(input.length() % bytesPerFrame == 0L) {
            input.close()
            "Ukuran file PCM tidak utuh terhadap batas frame."
        }
        frameCount = input.length() / bytesPerFrame
    }

    @Synchronized
    override fun readFrames(startFrame: Long, frameCount: Int, destination: FloatArray): Int {
        require(startFrame >= 0L) { "Frame awal tidak boleh negatif." }
        require(frameCount >= 0) { "Jumlah frame tidak boleh negatif." }
        require(destination.size.toLong() >= frameCount.toLong() * channelCount) {
            "Buffer tujuan terlalu kecil."
        }
        if (frameCount == 0 || startFrame >= this.frameCount) return 0

        val available = (this.frameCount - startFrame).coerceAtMost(frameCount.toLong()).toInt()
        val sampleCount = available * channelCount
        val byteCount = sampleCount * BYTES_PER_SAMPLE
        val bytes = ByteArray(byteCount)
        input.seek(startFrame * bytesPerFrame)
        input.readFully(bytes)

        for (sampleIndex in 0 until sampleCount) {
            val low = bytes[sampleIndex * 2].toInt() and 0xff
            val high = bytes[sampleIndex * 2 + 1].toInt()
            val signed = (high shl 8) or low
            destination[sampleIndex] = signed.toShort() / PCM16_SCALE
        }
        return available
    }

    @Synchronized
    override fun close() {
        input.close()
    }

    private companion object {
        const val BYTES_PER_SAMPLE = 2
        const val PCM16_SCALE = 32768f
    }
}
