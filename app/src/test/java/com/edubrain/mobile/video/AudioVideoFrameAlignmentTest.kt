package com.edubrain.mobile.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AudioVideoFrameAlignmentTest {
    @Test
    fun alignsCommonFrameRatesToPcmFrameBoundaries() {
        assertEquals(
            2_000L,
            AudioVideoFrameAlignment.audioFramesThroughVideoFrame(
                0L,
                VideoExportFrameSchedule(24, 24, 1_000L),
                48_000,
            ),
        )
        assertEquals(
            1_600L,
            AudioVideoFrameAlignment.audioFramesThroughVideoFrame(
                0L,
                VideoExportFrameSchedule(30, 30, 1_000L),
                48_000,
            ),
        )
        assertEquals(
            800L,
            AudioVideoFrameAlignment.audioFramesThroughVideoFrame(
                0L,
                VideoExportFrameSchedule(60, 60, 1_000L),
                48_000,
            ),
        )
    }

    @Test
    fun roundsNonIntegralAudioFrameBoundariesUpWithoutGaps() {
        val schedule = VideoExportFrameSchedule(24, 25, 1_001L)
        assertEquals(
            1_838L,
            AudioVideoFrameAlignment.audioFramesThroughVideoFrame(0L, schedule, 44_100),
        )
        assertEquals(
            3_675L,
            AudioVideoFrameAlignment.audioFramesThroughVideoFrame(1L, schedule, 44_100),
        )
        assertEquals(
            44_145L,
            AudioVideoFrameAlignment.audioFramesThroughVideoFrame(24L, schedule, 44_100),
        )
    }

    @Test
    fun totalAudioFramesCoversTheCompleteTimelineDuration() {
        assertEquals(48_048L, AudioVideoFrameAlignment.totalAudioFrames(1_001L, 48_000))
    }

    @Test
    fun rejectsInvalidFrameIndexAndSampleRate() {
        val schedule = VideoExportFrameSchedule(30, 30, 1_000L)
        assertThrows(IllegalArgumentException::class.java) {
            AudioVideoFrameAlignment.audioFramesThroughVideoFrame(30L, schedule, 48_000)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AudioVideoFrameAlignment.totalAudioFrames(1_000L, 7_999)
        }
    }
}
