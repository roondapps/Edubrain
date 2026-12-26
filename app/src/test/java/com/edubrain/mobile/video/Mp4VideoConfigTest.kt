package com.edubrain.mobile.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class Mp4VideoConfigTest {
    @Test
    fun acceptsEvenDimensionsAndSupportedFrameRates() {
        val config = Mp4VideoConfig(
            width = 1920,
            height = 1080,
            framesPerSecond = 30,
            bitRate = 8_000_000,
        )

        assertEquals(1920, config.width)
        assertEquals(1080, config.height)
        assertEquals(30, config.framesPerSecond)
    }

    @Test
    fun rejectsOddOrTooSmallDimensions() {
        assertThrows(IllegalArgumentException::class.java) {
            Mp4VideoConfig(width = 405, height = 720)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Mp4VideoConfig(width = 14, height = 720)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Mp4VideoConfig(width = 720, height = 719)
        }
    }

    @Test
    fun rejectsUnsupportedFrameRateAndUnsafeBitrate() {
        assertThrows(IllegalArgumentException::class.java) {
            Mp4VideoConfig(width = 1280, height = 720, framesPerSecond = 25)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Mp4VideoConfig(width = 1280, height = 720, bitRate = 100_000)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Mp4VideoConfig(width = 1280, height = 720, bitRate = 60_000_000)
        }
    }

    @Test
    fun convertsPortraitSettingsToEvenEncoderDimensions() {
        val config = Mp4VideoConfig.fromExportSettings(
            VideoExportSettings(aspectRatio = "9:16", height = 720, framesPerSecond = 30),
        )

        assertEquals(404, config.width)
        assertEquals(720, config.height)
        assertEquals(0, config.width % 2)
        assertEquals(0, config.height % 2)
    }

    @Test
    fun calculatesLandscapeAndSquareDimensions() {
        val landscape = Mp4VideoConfig.fromExportSettings(
            VideoExportSettings(aspectRatio = "16:9", height = 720),
        )
        val square = Mp4VideoConfig.fromExportSettings(
            VideoExportSettings(aspectRatio = "1:1", height = 720),
        )

        assertEquals(1280, landscape.width)
        assertEquals(720, landscape.height)
        assertEquals(720, square.width)
        assertEquals(720, square.height)
    }
}
