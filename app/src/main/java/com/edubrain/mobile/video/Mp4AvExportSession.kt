package com.edubrain.mobile.video

import android.view.Surface
import java.io.Closeable
import java.io.File

/**
 * Owns the H.264 encoder, AAC encoder, and shared two-track MP4 muxer.
 *
 * A renderer submits video frames to [videoInputSurface] and then calls
 * [drainVideoEncoder]. Mixed interleaved PCM16 chunks are submitted with
 * [queueAudioPcm16]. All operations must run on the same worker thread.
 */
class Mp4AvExportSession(
    outputFile: File,
    videoConfig: Mp4VideoConfig,
    audioConfig: AacAudioConfig = AacAudioConfig(),
) : Closeable {
    private enum class State { NEW, STARTED, FINISHED, CANCELLED, FAILED }

    private val muxer = Mp4AvMuxer(outputFile)
    private val videoEncoder = Mp4SurfaceEncoder(outputFile, videoConfig, muxer)
    private val audioEncoder = AacPcmEncoder(audioConfig, muxer.audioOutput())
    val audioSampleRate: Int = audioConfig.sampleRate
    val audioChannelCount: Int = audioConfig.channelCount
    private var state = State.NEW
    private var ownerThreadId: Long? = null

    val videoInputSurface: Surface
        get() {
            checkThread()
            check(state == State.STARTED) { "Sesi ekspor belum dimulai atau sudah selesai." }
            return videoEncoder.inputSurface
        }

    val videoFramesEncoded: Long get() = videoEncoder.samplesWritten
    val audioSamplesEncoded: Long get() = audioEncoder.samplesEncoded

    fun start() {
        check(state == State.NEW) { "Sesi ekspor hanya dapat dimulai satu kali." }
        ownerThreadId = Thread.currentThread().id
        try {
            muxer.start()
            videoEncoder.start()
            audioEncoder.start()
            state = State.STARTED
        } catch (error: Exception) {
            state = State.FAILED
            runCatching { videoEncoder.cancel() }
            runCatching { audioEncoder.cancel() }
            runCatching { muxer.cancel() }
            throw error
        }
    }

    /** Submit one mixed interleaved PCM16 chunk to the AAC encoder. */
    fun queueAudioPcm16(samples: ShortArray) {
        checkThread()
        check(state == State.STARTED) { "Sesi ekspor tidak sedang berjalan." }
        audioEncoder.queuePcm16(samples)
    }

    /** Drain H.264 output after the renderer has submitted a frame to the surface. */
    fun drainVideoEncoder(timeoutUs: Long = 10_000L): Boolean {
        checkThread()
        check(state == State.STARTED) { "Sesi ekspor tidak sedang berjalan." }
        return videoEncoder.drainEncoder(timeoutUs = timeoutUs)
    }

    /** Finish both codecs and finalize the MP4 after both tracks have emitted EOS. */
    fun finish() {
        checkThread()
        check(state == State.STARTED) { "Sesi ekspor tidak sedang berjalan." }
        try {
            videoEncoder.finish()
            audioEncoder.finish()
            muxer.finish()
            state = State.FINISHED
        } catch (error: Exception) {
            state = State.FAILED
            runCatching { videoEncoder.cancel() }
            runCatching { audioEncoder.cancel() }
            runCatching { muxer.cancel() }
            throw error
        }
    }

    fun cancel() {
        checkThread()
        if (state == State.FINISHED || state == State.CANCELLED) return
        state = State.CANCELLED
        runCatching { videoEncoder.cancel() }
        runCatching { audioEncoder.cancel() }
        runCatching { muxer.cancel() }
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
        check(ownerThreadId == Thread.currentThread().id) {
            "Sesi ekspor harus dijalankan pada thread worker yang sama."
        }
    }
}
