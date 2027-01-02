package com.edubrain.mobile.video

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/** H.264 MP4 output settings. Dimensions must be even for common AVC encoders. */
data class Mp4VideoConfig(
    val width: Int,
    val height: Int,
    val framesPerSecond: Int = 30,
    val bitRate: Int = 8_000_000,
    val iFrameIntervalSeconds: Int = 2,
) {
    init {
        require(width >= 16 && width % 2 == 0) { "Lebar video harus genap dan minimal 16 piksel." }
        require(height >= 16 && height % 2 == 0) { "Tinggi video harus genap dan minimal 16 piksel." }
        require(framesPerSecond in setOf(24, 30, 60)) { "Frame rate harus 24, 30, atau 60 FPS." }
        require(bitRate in 500_000..50_000_000) { "Bitrate harus antara 500 kbps dan 50 Mbps." }
        require(iFrameIntervalSeconds in 1..10) { "Interval keyframe harus 1 sampai 10 detik." }
    }

    companion object {
        fun fromExportSettings(settings: VideoExportSettings): Mp4VideoConfig {
            val width = settings.width / 2 * 2
            val height = settings.height / 2 * 2
            val pixelsPerSecond = width.toLong() * height.toLong() * settings.framesPerSecond
            val bitRate = (pixelsPerSecond / 5L).coerceIn(2_000_000L, 20_000_000L).toInt()
            return Mp4VideoConfig(
                width = width,
                height = height,
                framesPerSecond = settings.framesPerSecond,
                bitRate = bitRate,
            )
        }
    }
}

/**
 * Surface-input H.264 encoder and MP4 muxer.
 *
 * A renderer must draw every scheduled frame into [inputSurface], set the EGL
 * presentation timestamp to the frame's presentationTimeUs, then call
 * [drainEncoder]. This class deliberately does not pretend to render frames:
 * it owns only MediaCodec/MediaMuxer and the lifecycle of the output file.
 *
 * All methods must be called from the same thread that calls [start].
 */
class Mp4SurfaceEncoder(
    private val outputFile: File,
    private val config: Mp4VideoConfig,
    private val avMuxer: Mp4AvMuxer? = null,
) : Closeable {
    private enum class State { NEW, STARTED, FINISHED, CANCELLED, FAILED }

    private var state = State.NEW
    private var ownerThreadId: Long? = null
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var muxerStarted = false
    private var videoTrackIndex = -1
    private var input: Surface? = null
    private val bufferInfo = MediaCodec.BufferInfo()
    private var encodedSampleCount = 0L

    val inputSurface: Surface
        get() {
            checkThread()
            check(state == State.STARTED) { "Encoder belum dimulai atau sudah ditutup." }
            return checkNotNull(input)
        }

    val samplesWritten: Long get() = encodedSampleCount

    fun start(): Surface {
        check(state == State.NEW) { "Encoder hanya dapat dimulai satu kali." }
        ownerThreadId = Thread.currentThread().id
        try {
            if (avMuxer == null) {
                outputFile.parentFile?.let { parent ->
                    if (!parent.exists() && !parent.mkdirs()) {
                        throw IOException("Folder keluaran tidak dapat dibuat: ${parent.absolutePath}")
                    }
                }
                if (outputFile.exists() && !outputFile.delete()) {
                    throw IOException("File keluaran lama tidak dapat ditimpa.")
                }
            }

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, config.width, config.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, config.bitRate)
                setInteger(MediaFormat.KEY_FRAME_RATE, config.framesPerSecond)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, config.iFrameIntervalSeconds)
            }
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec = encoder
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            input = encoder.createInputSurface()
            if (avMuxer == null) {
                muxer = MediaMuxer(
                    outputFile.absolutePath,
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
                )
            }
            encoder.start()
            state = State.STARTED
            return checkNotNull(input)
        } catch (error: Exception) {
            state = State.FAILED
            releaseResources(deleteOutput = true)
            throw error
        }
    }

    /**
     * Drain encoded output after a frame is submitted to [inputSurface].
     * Returns true once the encoder has emitted its end-of-stream buffer.
     */
    fun drainEncoder(endOfStream: Boolean = false, timeoutUs: Long = 10_000L): Boolean {
        checkThread()
        check(state == State.STARTED) { "Encoder tidak sedang berjalan." }
        require(timeoutUs >= 0L) { "Timeout tidak boleh negatif." }

        while (true) {
            when (val outputIndex = checkNotNull(codec).dequeueOutputBuffer(bufferInfo, timeoutUs)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return false
                }
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (avMuxer != null) {
                        avMuxer.addVideoTrack(checkNotNull(codec).outputFormat)
                    } else {
                        check(!muxerStarted) { "Format encoder berubah lebih dari satu kali." }
                        videoTrackIndex = checkNotNull(muxer).addTrack(checkNotNull(codec).outputFormat)
                        checkNotNull(muxer).start()
                        muxerStarted = true
                    }
                }
                MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                else -> if (outputIndex >= 0) {
                    val encoder = checkNotNull(codec)
                    val outputBuffer = encoder.getOutputBuffer(outputIndex)
                    val codecConfig = bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (bufferInfo.size > 0 && !codecConfig) {
                        val sample = checkNotNull(outputBuffer) { "Buffer output encoder kosong." }
                        sample.position(bufferInfo.offset)
                        sample.limit(bufferInfo.offset + bufferInfo.size)
                        if (avMuxer != null) {
                            val bytes = ByteArray(bufferInfo.size)
                            sample.get(bytes)
                            avMuxer.writeVideoSample(bytes, bufferInfo.presentationTimeUs, bufferInfo.flags)
                        } else {
                            check(muxerStarted) { "Muxer belum menerima format track video." }
                            checkNotNull(muxer).writeSampleData(videoTrackIndex, sample, bufferInfo)
                        }
                        encodedSampleCount += 1
                    }
                    val outputEos = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    encoder.releaseOutputBuffer(outputIndex, false)
                    if (outputEos) return true
                }
            }
        }
    }

    /** Finish the input surface, drain EOS, and finalize a playable MP4 container. */
    fun finish() {
        checkThread()
        check(state == State.STARTED) { "Encoder tidak sedang berjalan." }
        try {
            checkNotNull(codec).signalEndOfInputStream()
            while (!drainEncoder(endOfStream = true, timeoutUs = 10_000L)) {
                // EOS is drained until MediaCodec reports BUFFER_FLAG_END_OF_STREAM.
            }
            check((avMuxer != null || muxerStarted) && encodedSampleCount > 0L) {
                "Encoder tidak menghasilkan frame video."
            }
            if (avMuxer != null) avMuxer.markVideoEndOfStream()
            state = State.FINISHED
            releaseResources(deleteOutput = false)
        } catch (error: Exception) {
            state = State.FAILED
            releaseResources(deleteOutput = true)
            throw error
        }
    }

    /** Aborts export and removes the incomplete output file. */
    fun cancel() {
        checkThread()
        if (state == State.FINISHED || state == State.CANCELLED) return
        state = State.CANCELLED
        releaseResources(deleteOutput = true)
    }

    override fun close() {
        if (state == State.NEW) {
            state = State.CANCELLED
            return
        }
        if (ownerThreadId != null) checkThread()
        if (state == State.STARTED || state == State.FAILED) cancel()
    }

    private fun checkThread() {
        val owner = ownerThreadId
        check(owner == null || owner == Thread.currentThread().id) {
            "Operasi MediaCodec harus berjalan pada thread yang sama."
        }
    }

    private fun releaseResources(deleteOutput: Boolean) {
        runCatching { input?.release() }
        input = null
        runCatching {
            codec?.let { encoder ->
                runCatching { encoder.stop() }
                encoder.release()
            }
        }
        codec = null
        runCatching {
            muxer?.let { outputMuxer ->
                if (muxerStarted) runCatching { outputMuxer.stop() }
                outputMuxer.release()
            }
        }
        muxer = null
        muxerStarted = false
        if (deleteOutput) {
            val activeAvMuxer = avMuxer
            if (activeAvMuxer != null) runCatching { activeAvMuxer.cancel() }
            else runCatching { outputFile.delete() }
        }
    }
}
