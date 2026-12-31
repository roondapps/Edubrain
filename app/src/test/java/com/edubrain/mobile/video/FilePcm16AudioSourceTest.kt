package com.edubrain.mobile.video

import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FilePcm16AudioSourceTest {
    @Test
    fun readsLittleEndianPcm16FromRequestedFrameWithoutLoadingWholeFile() {
        val file = pcmFile(shortArrayOf(-32768, -16384, 0, 16384, 32767, 8192))
        FilePcm16AudioSource(file, sampleRate = 48_000, channelCount = 2).use { source ->
            assertEquals(3L, source.frameCount)
            val output = FloatArray(4)
            assertEquals(2, source.readFrames(1L, 2, output))
            assertArrayEquals(floatArrayOf(0f, 0.5f, 32767f / 32768f, 0.25f), output, 0.00001f)
        }
        file.delete()
    }

    @Test
    fun returnsOnlyAvailableFramesAtEndOfFile() {
        val file = pcmFile(shortArrayOf(16384, -16384))
        FilePcm16AudioSource(file, sampleRate = 44_100, channelCount = 1).use { source ->
            val output = FloatArray(4)
            assertEquals(2, source.readFrames(0L, 4, output))
            assertArrayEquals(floatArrayOf(0.5f, -0.5f, 0f, 0f), output, 0.00001f)
            assertEquals(0, source.readFrames(2L, 1, FloatArray(1)))
        }
        file.delete()
    }

    @Test
    fun rejectsInvalidFrameAndBufferArguments() {
        val file = pcmFile(shortArrayOf(1, 2))
        FilePcm16AudioSource(file, sampleRate = 48_000, channelCount = 2).use { source ->
            assertThrows(IllegalArgumentException::class.java) {
                source.readFrames(-1L, 1, FloatArray(2))
            }
            assertThrows(IllegalArgumentException::class.java) {
                source.readFrames(0L, 2, FloatArray(2))
            }
        }
        file.delete()
    }

    @Test
    fun rejectsPartialPcmFrame() {
        val file = File.createTempFile("edubrain-pcm-", ".raw")
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertThrows(IllegalArgumentException::class.java) {
            FilePcm16AudioSource(file, sampleRate = 48_000, channelCount = 2)
        }
        file.delete()
    }

    private fun pcmFile(samples: ShortArray): File {
        val file = File.createTempFile("edubrain-pcm-", ".raw")
        RandomAccessFile(file, "rw").use { output ->
            samples.forEach { sample ->
                output.write(sample.toInt() and 0xff)
                output.write((sample.toInt() shr 8) and 0xff)
            }
        }
        return file
    }
}
