package com.edubrain.mobile.video

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LinearPcmAudioResamplerTest {
    @Test
    fun upsamplesWithLinearInterpolationAndClampsLastSample() {
        val resampler = LinearPcmAudioResampler(
            source = ArraySource(floatArrayOf(0f, 0.25f, 0.5f), sampleRate = 8_000, channelCount = 1),
            sampleRate = 16_000,
        )
        assertEquals(6L, resampler.frameCount)
        val output = FloatArray(6)
        assertEquals(6, resampler.readFrames(0L, 6, output))
        assertArrayEquals(floatArrayOf(0f, 0.125f, 0.25f, 0.375f, 0.5f, 0.5f), output, 0.0001f)
    }

    @Test
    fun downsamplesBySamplingAtOutputFramePositions() {
        val resampler = LinearPcmAudioResampler(
            source = ArraySource(floatArrayOf(0f, 0.25f, 0.5f, 0.75f), sampleRate = 16_000, channelCount = 1),
            sampleRate = 8_000,
        )
        val output = FloatArray(2)
        assertEquals(2, resampler.readFrames(0L, 2, output))
        assertArrayEquals(floatArrayOf(0f, 0.5f), output, 0.0001f)
    }

    @Test
    fun readsStereoChannelsIndependentlyAndSupportsOffsets() {
        val source = ArraySource(
            floatArrayOf(0f, 1f, 0.5f, 0.5f, 1f, 0f),
            sampleRate = 8_000,
            channelCount = 2,
        )
        val resampler = LinearPcmAudioResampler(source, sampleRate = 16_000)
        val output = FloatArray(4)
        assertEquals(2, resampler.readFrames(1L, 2, output))
        assertArrayEquals(floatArrayOf(0.25f, 0.75f, 0.5f, 0.5f), output, 0.0001f)
    }

    @Test
    fun returnsOnlyRemainingOutputFrames() {
        val resampler = LinearPcmAudioResampler(
            source = ArraySource(floatArrayOf(0.1f, 0.2f), sampleRate = 8_000, channelCount = 1),
            sampleRate = 8_000,
        )
        val output = FloatArray(4)
        assertEquals(2, resampler.readFrames(0L, 4, output))
        assertEquals(0, resampler.readFrames(2L, 1, FloatArray(1)))
    }

    @Test
    fun rejectsInvalidBufferAndOversizedInputRequest() {
        val source = ArraySource(FloatArray(100), sampleRate = 8_000, channelCount = 1)
        val resampler = LinearPcmAudioResampler(source, sampleRate = 8_000, maxInputChunkFrames = 4)
        assertThrows(IllegalArgumentException::class.java) {
            resampler.readFrames(0L, 2, FloatArray(1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            resampler.readFrames(0L, 10, FloatArray(10))
        }
    }

    private class ArraySource(
        private val samples: FloatArray,
        override val sampleRate: Int,
        override val channelCount: Int,
    ) : SizedPcmAudioSource {
        override val frameCount: Long = (samples.size / channelCount).toLong()

        override fun readFrames(startFrame: Long, frameCount: Int, destination: FloatArray): Int {
            require(startFrame >= 0L && frameCount >= 0)
            require(destination.size >= frameCount * channelCount)
            if (startFrame >= this.frameCount) return 0
            val count = (this.frameCount - startFrame).coerceAtMost(frameCount.toLong()).toInt()
            samples.copyInto(
                destination,
                destinationOffset = 0,
                startIndex = startFrame.toInt() * channelCount,
                endIndex = (startFrame.toInt() + count) * channelCount,
            )
            return count
        }
    }
}
