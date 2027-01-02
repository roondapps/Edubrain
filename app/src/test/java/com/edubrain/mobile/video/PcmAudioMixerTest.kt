package com.edubrain.mobile.video

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PcmAudioMixerTest {
    @Test
    fun mixesStereoClipAtItsTimelineOffset() {
        val source = ConstantSource(sample = 0.5f, channelCount = 2)
        val mixer = mixer(
            clips = listOf(clip(start = 1L, end = 2L, sourceEnd = 1L)),
            sources = mapOf("audio" to source),
        )
        val output = FloatArray(32)
        mixer.mixChunk(0L, 16, output)
        assertArrayEquals(
            FloatArray(32).also { values -> for (index in 8 until 16) { values[index * 2] = 0.5f; values[index * 2 + 1] = 0.5f } },
            output, 0.0001f,
        )
        assertEquals(0L, source.lastReadStartFrame)
    }

    @Test
    fun appliesVolumeAndLinearFadeInAndFadeOut() {
        val mixer = mixer(
            clips = listOf(clip(end = 100L, sourceEnd = 100L, volume = 0.8f, fadeIn = 50L, fadeOut = 50L)),
            sources = mapOf("audio" to ConstantSource(1f, 1)),
            outputChannels = 1,
        )
        val output = FloatArray(800)
        mixer.mixChunk(0L, 800, output)
        assertEquals(0.002f, output[0], 0.0001f)
        assertEquals(0.8f, output[399], 0.0001f)
        assertEquals(0.8f, output[400], 0.0001f)
        assertEquals(0.002f, output[799], 0.0001f)
    }

    @Test
    fun mixesOverlappingClipsAndClampsOutput() {
        val mixer = mixer(
            clips = listOf(clip("first", 0L, 100L, 100L), clip("second", 0L, 100L, 100L)),
            sources = mapOf("first" to ConstantSource(0.75f, 1), "second" to ConstantSource(0.75f, 1)),
        )
        val output = FloatArray(4)
        mixer.mixChunk(0L, 2, output)
        assertArrayEquals(FloatArray(4) { 1f }, output, 0.0001f)
    }

    @Test
    fun mutedClipDoesNotRequireDecodedSource() {
        val mixer = mixer(clips = listOf(clip(muted = true)), sources = emptyMap())
        val output = FloatArray(4) { 9f }
        mixer.mixChunk(0L, 2, output)
        assertArrayEquals(FloatArray(4), output, 0f)
    }

    @Test
    fun convertsMonoToStereoAndStereoToMono() {
        val monoMixer = mixer(
            clips = listOf(clip(end = 100L, sourceEnd = 100L)),
            sources = mapOf("audio" to ConstantSource(0.25f, 1)),
            outputChannels = 2,
        )
        val stereoOutput = FloatArray(4)
        monoMixer.mixChunk(0L, 2, stereoOutput)
        assertArrayEquals(floatArrayOf(0.25f, 0.25f, 0.25f, 0.25f), stereoOutput, 0.0001f)

        val stereoMixer = mixer(
            clips = listOf(clip(end = 100L, sourceEnd = 100L)),
            sources = mapOf("audio" to ConstantSource(0.5f, 2)),
            outputChannels = 1,
        )
        val monoOutput = FloatArray(2)
        stereoMixer.mixChunk(0L, 2, monoOutput)
        assertArrayEquals(floatArrayOf(0.5f, 0.5f), monoOutput, 0.0001f)
    }

    @Test
    fun rejectsMissingSourceAndMismatchedSampleRate() {
        assertThrows(IllegalArgumentException::class.java) {
            mixer(clips = listOf(clip()), sources = emptyMap())
        }
        assertThrows(IllegalArgumentException::class.java) {
            mixer(
                clips = listOf(clip()),
                sources = mapOf("audio" to ConstantSource(0.5f, 2, sampleRate = 44_100)),
            )
        }
    }

    @Test
    fun rejectsInvalidChunkSizeAndBuffer() {
        val mixer = mixer(
            clips = listOf(clip(end = 100L, sourceEnd = 100L)),
            sources = mapOf("audio" to ConstantSource(0.5f, 2)),
        )
        assertThrows(IllegalArgumentException::class.java) { mixer.mixChunk(0L, 0, FloatArray(0)) }
        assertThrows(IllegalArgumentException::class.java) { mixer.mixChunk(0L, 2, FloatArray(3)) }
    }

    @Test
    fun convertsFloatToSignedPcm16() {
        val mixer = mixer(clips = emptyList(), sources = emptyMap())
        assertArrayEquals(
            shortArrayOf(Short.MIN_VALUE, -16_384, 0, 16_383, Short.MAX_VALUE),
            mixer.toPcm16(floatArrayOf(-1f, -0.5f, 0f, 0.5f, 1f)),
        )
    }

    private fun mixer(
        clips: List<AudioTimelineClip>,
        sources: Map<String, PcmAudioSource>,
        outputChannels: Int = 2,
    ) = PcmAudioMixer(
        plan = AudioTimelinePlan("mixer-test", clips, emptyList()),
        sources = sources,
        format = PcmMixFormat(sampleRate = 8_000, channelCount = outputChannels),
    )

    private fun clip(
        assetId: String = "audio",
        start: Long = 0L,
        end: Long = 100L,
        sourceEnd: Long = end - start,
        volume: Float = 1f,
        muted: Boolean = false,
        fadeIn: Long = 0L,
        fadeOut: Long = 0L,
    ) = AudioTimelineClip(
        id = "clip-" + assetId,
        sceneIndex = 1,
        assetId = assetId,
        label = assetId,
        timelineStartMillis = start,
        timelineEndMillis = end,
        sourceStartMillis = 0L,
        sourceEndMillis = sourceEnd,
        volume = volume,
        muted = muted,
        fadeInMillis = fadeIn,
        fadeOutMillis = fadeOut,
    )

    private class ConstantSource(
        private val sample: Float,
        override val channelCount: Int,
        override val sampleRate: Int = 8_000,
    ) : PcmAudioSource {
        var lastReadStartFrame = -1L
        override fun readFrames(startFrame: Long, frameCount: Int, destination: FloatArray): Int {
            lastReadStartFrame = startFrame
            require(destination.size >= frameCount * channelCount)
            for (index in 0 until frameCount * channelCount) destination[index] = sample
            return frameCount
        }
    }
}
