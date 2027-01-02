package com.edubrain.mobile.video

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import java.io.Closeable
import java.io.IOException
import java.nio.ByteOrder

/** AAC-LC encoding settings for mixed PCM audio. */
data class AacAudioConfig(
    val sampleRate: Int = 48_000,
    val channelCount: Int = 2,
    val bitRate: Int = 192_000,
) {
    init {
        require(sampleRate in 8_000..96_000) { "Sample rate AAC harus 8 kHz sampai 96 kHz." }
        require(channelCount in 1..2) { "Encoder AAC mendukung mono atau stereo." }
        require(bitRate in 32_000..512_000) { "Bitrate AAC harus 32 kbps sampai 512 kbps." }
    }
}

/** Encoded AAC access unit copied out before its MediaCodec buffer is released. */
data class AacEncodedSample(
    val data: ByteArray,
    val presentationTimeUs: Long,
    val flags: Int,
)

/** Receives AAC track format and encoded samples for a future MP4 muxer. */
interface AacEncodedOutput {
    fun onOutputFormat(format: MediaFormat)
    fun onEncodedSample(sample: AacEncodedSample)
    fun onEndOfStream() = Unit
}

/**
 * Streaming AAC-LC encoder for interleaved signed PCM16 input.
 *
 * The caller feeds bounded chunks from PcmAudioMixer. Output access units are
 * copied and delivered immediately, so callers can forward them to a muxer
 * without retaining an entire soundtrack in memory.
 *
 * All methods and callbacks run on the thread that calls start().
 */
class AacPcmEncoder(
    private val config: AacAudioConfig,
    private val output: AacEncodedOutput,
) : Closeable {
    private enum class State { NEW, STARTED, FINISHED, CANCELLED, FAILED }

    private var state = State.NEW
    private var ownerThreadId: Long? = null
    private var codec: MediaCodec? = null
    private val bufferInfo = MediaCodec.BufferInfo()
    private var submittedFrames = 0L
    private var encodedSamples = 0L
    private var outputFormatReported = false

    val framesSubmitted: Long get() = submittedFrames
    val samplesEncoded: Long get() = encodedSamples

    fun start() {
        check(state == State.NEW) { "Encoder AAC hanya dapat dimulai satu kali." }
        ownerThreadId = Thread.currentThread().id
        try {
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                config.sampleRate,
                config.channelCount,
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, config.bitRate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_INPUT_SIZE_BYTES)
                setInteger(MediaFormat.KEY_PCM_ENCODING, android.media.AudioFormat.ENCODING_PCM_16BIT)
            }
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec = encoder
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            state = State.STARTED
        } catch (error: Exception) {
            state = State.FAILED
            releaseCodec()
            throw error
        }
    }

    /** Encode one interleaved PCM16 chunk. The input array must contain complete frames. */
    fun queuePcm16(samples: ShortArray) {
        checkThread()
        check(state == State.STARTED) { "Encoder AAC tidak sedang berjalan." }
        val samplesPerFrame = config.channelCount
        require(samples.isNotEmpty() && samples.size % samplesPerFrame == 0) {
            "Input PCM harus berisi frame lengkap."
        }

        try {
            var sampleOffset = 0
            while (sampleOffset < samples.size) {
                val encoder = checkNotNull(codec)
                val inputIndex = awaitInputBuffer(encoder)
                val inputBuffer = encoder.getInputBuffer(inputIndex)
                    ?: throw IOException("Buffer input AAC tidak tersedia.")
                inputBuffer.clear()
                inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
                val framesCapacity = inputBuffer.remaining() / (samplesPerFrame * BYTES_PER_SAMPLE)
                if (framesCapacity <= 0) {
                    encoder.queueInputBuffer(inputIndex, 0, 0, 0L, 0)
                    throw IOException("Kapasitas buffer input AAC terlalu kecil.")
                }
                val remainingFrames = (samples.size - sampleOffset) / samplesPerFrame
                val framesToQueue = minOf(framesCapacity, remainingFrames)
                val samplesToQueue = framesToQueue * samplesPerFrame
                for (index in 0 until samplesToQueue) {
                    inputBuffer.putShort(samples[sampleOffset + index])
                }
                val ptsUs = framesToUs(submittedFrames)
                encoder.queueInputBuffer(
                    inputIndex,
                    0,
                    samplesToQueue * BYTES_PER_SAMPLE,
                    ptsUs,
                    0,
                )
                submittedFrames += framesToQueue
                sampleOffset += samplesToQueue
                drainAvailable()
            }
        } catch (error: Exception) {
            state = State.FAILED
            releaseCodec()
            throw error
        }
    }

    /** Signals EOS and drains all encoded AAC access units. */
    fun finish() {
        checkThread()
        check(state == State.STARTED) { "Encoder AAC tidak sedang berjalan." }
        try {
            val encoder = checkNotNull(codec)
            val inputIndex = awaitInputBuffer(encoder)
            encoder.queueInputBuffer(
                inputIndex,
                0,
                0,
                framesToUs(submittedFrames),
                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
            )
            var eos = false
            while (!eos) {
                eos = drainAvailable()
            }
            check(outputFormatReported) { "Encoder AAC tidak menghasilkan format output." }
            check(encodedSamples > 0L) { "Encoder AAC tidak menghasilkan sampel." }
            output.onEndOfStream()
            state = State.FINISHED
            releaseCodec()
        } catch (error: Exception) {
            state = State.FAILED
            releaseCodec()
            throw error
        }
    }

    fun cancel() {
        checkThread()
        if (state == State.FINISHED || state == State.CANCELLED) return
        state = State.CANCELLED
        releaseCodec()
    }

    override fun close() {
        if (state == State.NEW) {
            state = State.CANCELLED
            return
        }
        if (ownerThreadId != null) checkThread()
        if (state == State.STARTED || state == State.FAILED) cancel()
    }

    private fun awaitInputBuffer(encoder: MediaCodec): Int {
        while (true) {
            val index = encoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
            if (index >= 0) return index
            drainAvailable()
        }
    }

    /** Returns true only after the encoder's output EOS buffer is received. */
    private fun drainAvailable(): Boolean {
        val encoder = checkNotNull(codec)
        while (true) {
            when (val index = encoder.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> return false
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    check(!outputFormatReported) { "Format AAC berubah lebih dari satu kali." }
                    output.onOutputFormat(encoder.outputFormat)
                    outputFormatReported = true
                }
                MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                else -> if (index >= 0) {
                    val buffer = encoder.getOutputBuffer(index)
                    val codecConfig = bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (bufferInfo.size > 0 && !codecConfig) {
                        val source = checkNotNull(buffer) { "Buffer output AAC kosong." }
                        source.position(bufferInfo.offset)
                        source.limit(bufferInfo.offset + bufferInfo.size)
                        val bytes = ByteArray(bufferInfo.size)
                        source.get(bytes)
                        output.onEncodedSample(
                            AacEncodedSample(
                                data = bytes,
                                presentationTimeUs = bufferInfo.presentationTimeUs,
                                flags = bufferInfo.flags,
                            ),
                        )
                        encodedSamples += 1L
                    }
                    val eos = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    encoder.releaseOutputBuffer(index, false)
                    if (eos) return true
                }
            }
        }
    }

    private fun framesToUs(frames: Long): Long =
        frames * MICROSECONDS_PER_SECOND / config.sampleRate

    private fun checkThread() {
        check(ownerThreadId == Thread.currentThread().id) {
            "Operasi MediaCodec AAC harus berjalan pada thread pemilik encoder."
        }
    }

    private fun releaseCodec() {
        runCatching {
            codec?.let { encoder ->
                runCatching { encoder.stop() }
                encoder.release()
            }
        }
        codec = null
    }

    private companion object {
        const val BYTES_PER_SAMPLE = 2
        const val CODEC_TIMEOUT_US = 10_000L
        const val MICROSECONDS_PER_SECOND = 1_000_000L
        const val MAX_INPUT_SIZE_BYTES = 256 * 1024
    }
}
