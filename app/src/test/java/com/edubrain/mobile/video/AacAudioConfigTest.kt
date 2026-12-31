package com.edubrain.mobile.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AacAudioConfigTest {
    @Test
    fun acceptsSupportedMonoAndStereoFormats() {
        assertEquals(48_000, AacAudioConfig().sampleRate)
        assertEquals(2, AacAudioConfig().channelCount)
        assertEquals(44_100, AacAudioConfig(sampleRate = 44_100, channelCount = 1).sampleRate)
    }

    @Test
    fun rejectsUnsupportedSampleRate() {
        assertThrows(IllegalArgumentException::class.java) {
            AacAudioConfig(sampleRate = 7_999)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AacAudioConfig(sampleRate = 96_001)
        }
    }

    @Test
    fun rejectsUnsupportedChannelCount() {
        assertThrows(IllegalArgumentException::class.java) {
            AacAudioConfig(channelCount = 3)
        }
    }

    @Test
    fun rejectsBitrateOutsideSupportedRange() {
        assertThrows(IllegalArgumentException::class.java) {
            AacAudioConfig(bitRate = 31_999)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AacAudioConfig(bitRate = 512_001)
        }
    }
}
