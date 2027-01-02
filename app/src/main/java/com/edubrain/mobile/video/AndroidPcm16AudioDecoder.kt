package com.edubrain.mobile.video

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Metadata for a decoded, little-endian signed PCM16 audio file. */
data class DecodedPcmAudio(
    val file: File,
    val sampleRate: Int,
    val channelCount: Int,
    val frameCount: Long,
) {
    val durationMillis: Long
        get() = frameCount * 1_000L / sampleRate
}

/**
 * Decodes the first audio track of a local media file into a disk-backed PCM16 file.
 *
 * Decoding is synchronous and must be run on a worker thread. PCM is streamed
 * directly to disk; the complete decoded track is never retained in memory.
 * The resulting file can be opened with [FilePcm16AudioSource].
 */
class AndroidPcm16AudioDecoder {
    fun decodeToFile(inputFile: File, outputFile: File): DecodedPcmAudio {
        require(inputFile.isFile && inputFile.canRead()) {
            "File sumber audio tidak ditemukan atau tidak dapat dibaca."
        }
        require(inputFile.canonicalFile != outputFile.canonicalFile) {
            "File PCM keluaran tidak boleh sama dengan file sumber."
        }

        outputFile.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs()) {
                throw IOException("Folder PCM tidak dapat dibuat: ${parent.absolutePath}")
            }
        }
        if (outputFile.exists() && !outputFile.delete()) {
            throw IOException("File PCM lama tidak dapat ditimpa.")
        }

        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var decoderStarted = false
        var outputFormat: MediaFormat? = null
        var totalFrames = 0L
        var inputEosQueued = false
        var outputEosReached = false

        try {
            extractor.setDataSource(inputFile.absolutePath)
            val audioTrack = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: throw IOException("Track audio tidak ditemukan pada file sumber.")

            extractor.selectTrack(audioTrack)
            val inputFormat = extractor.getTrackFormat(audioTrack)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IOException("Format MIME audio tidak tersedia.")
            val codec = MediaCodec.createDecoderByType(mime)
            decoder = codec
            codec.configure(inputFormat, null, null, 0)
            codec.start()
            decoderStarted = true

            FileOutputStream(outputFile, false).use { pcmOutput ->
                val info = MediaCodec.BufferInfo()
                while (!outputEosReached) {
                    if (!inputEosQueued) {
                        val inputIndex = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                        if (inputIndex >= 0) {
                            val inputBuffer = codec.getInputBuffer(inputIndex)
                                ?: throw IOException("Buffer input decoder tidak tersedia.")
                            inputBuffer.clear()
                            val sampleSize = extractor.readSampleData(inputBuffer, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inputIndex, 0, 0, 0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputEosQueued = true
                            } else {
                                codec.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    sampleSize,
                                    extractor.sampleTime.coerceAtLeast(0L),
                                    0,
                                )
                                extractor.advance()
                            }
                        }
                    }

                    when (val outputIndex = codec.dequeueOutputBuffer(info, CODEC_TIMEOUT_US)) {
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            outputFormat = codec.outputFormat
                            validatePcmFormat(outputFormat!!)
                        }
                        MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                        else -> if (outputIndex >= 0) {
                            val buffer = codec.getOutputBuffer(outputIndex)
                                ?: throw IOException("Buffer output decoder tidak tersedia.")
                            if (info.size > 0) {
                                val format = outputFormat
                                    ?: throw IOException("Decoder belum melaporkan format PCM.")
                                val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                val bytesPerFrame = channels * BYTES_PER_SAMPLE
                                if (info.size % bytesPerFrame != 0) {
                                    throw IOException("Output decoder berisi PCM yang tidak sejajar dengan frame.")
                                }
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                val chunk = ByteArray(info.size)
                                buffer.get(chunk)
                                pcmOutput.write(chunk)
                                totalFrames += (info.size / bytesPerFrame).toLong()
                                // Keep the format read here so unexpected codec format changes
                                // are validated before any further PCM bytes are accepted.
                                check(sampleRate in MIN_SAMPLE_RATE..MAX_SAMPLE_RATE)
                            }
                            outputEosReached =
                                info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            codec.releaseOutputBuffer(outputIndex, false)
                        }
                    }
                }
            }

            val finalFormat = outputFormat
                ?: throw IOException("Decoder tidak menghasilkan format PCM.")
            val sampleRate = finalFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = finalFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            if (totalFrames <= 0L) throw IOException("Decoder tidak menghasilkan data audio.")
            return DecodedPcmAudio(outputFile, sampleRate, channels, totalFrames)
        } catch (error: Exception) {
            runCatching { outputFile.delete() }
            throw error
        } finally {
            if (decoderStarted) runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun validatePcmFormat(format: MediaFormat) {
        val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else {
            AudioFormat.ENCODING_PCM_16BIT
        }
        require(sampleRate in MIN_SAMPLE_RATE..MAX_SAMPLE_RATE) {
            "Sample rate hasil decoder harus 8 kHz sampai 192 kHz."
        }
        require(channels in 1..2) { "Audio hasil decoder harus mono atau stereo." }
        require(encoding == AudioFormat.ENCODING_PCM_16BIT) {
            "Decoder harus menghasilkan PCM 16-bit; format PCM lain belum didukung."
        }
    }

    private companion object {
        const val CODEC_TIMEOUT_US = 10_000L
        const val BYTES_PER_SAMPLE = 2
        const val MIN_SAMPLE_RATE = 8_000
        const val MAX_SAMPLE_RATE = 192_000
    }
}
