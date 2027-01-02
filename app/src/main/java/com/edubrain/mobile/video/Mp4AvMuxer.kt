package com.edubrain.mobile.video

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.PriorityQueue

/**
 * Combines encoded H.264 video and AAC audio into one MP4 file.
 *
 * Both output formats must be registered before MediaMuxer starts. Encoded
 * samples arriving before the second format are retained in a bounded queue
 * and flushed in presentation-time order once both tracks are available.
 *
 * All methods must be called on the thread that calls start().
 */
class Mp4AvMuxer(
    private val outputFile: File,
    private val maxBufferedSamples: Int = DEFAULT_MAX_BUFFERED_SAMPLES,
    private val maxBufferedBytes: Long = DEFAULT_MAX_BUFFERED_BYTES,
) : Closeable {
    private enum class Track { VIDEO, AUDIO }
    private enum class State { NEW, STARTED, FINISHED, CANCELLED, FAILED }

    private data class PendingSample(
        val track: Track,
        val data: ByteArray,
        val presentationTimeUs: Long,
        val flags: Int,
        val sequence: Long,
    )

    private val pending = PriorityQueue<PendingSample>(
        compareBy<PendingSample> { it.presentationTimeUs }.thenBy { it.sequence },
    )
    private var pendingBytes = 0L
    private var sequence = 0L
    private var ownerThreadId: Long? = null
    private var state = State.NEW
    private var muxer: MediaMuxer? = null
    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var videoEos = false
    private var audioEos = false
    private var samplesWritten = 0L
    private var videoTimestampOriginUs: Long? = null
    private var audioTimestampOriginUs: Long? = null
    private var lastVideoTimestampUs: Long? = null
    private var lastAudioTimestampUs: Long? = null

    init {
        require(maxBufferedSamples in 1..MAX_BUFFERED_SAMPLES) {
            "Batas sampel tertunda harus 1 sampai $MAX_BUFFERED_SAMPLES."
        }
        require(maxBufferedBytes in 1L..MAX_BUFFERED_BYTES) {
            "Batas byte tertunda harus 1 sampai $MAX_BUFFERED_BYTES."
        }
    }

    val isStarted: Boolean get() = state == State.STARTED
    val encodedSamplesWritten: Long get() = samplesWritten

    /** Creates the muxer. Track formats can then be registered in either order. */
    fun start() {
        check(state == State.NEW) { "Muxer MP4 hanya dapat dimulai satu kali." }
        ownerThreadId = Thread.currentThread().id
        try {
            outputFile.parentFile?.let { parent ->
                if (!parent.exists() && !parent.mkdirs()) {
                    throw IOException("Folder keluaran tidak dapat dibuat: ${parent.absolutePath}")
                }
            }
            if (outputFile.exists() && !outputFile.delete()) {
                throw IOException("File keluaran lama tidak dapat ditimpa.")
            }
            muxer = MediaMuxer(
                outputFile.absolutePath,
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
            )
            state = State.STARTED
        } catch (error: Exception) {
            state = State.FAILED
            release(deleteOutput = true)
            throw error
        }
    }

    fun addVideoTrack(format: MediaFormat) {
        checkThread()
        checkAcceptingTracks()
        check(videoTrackIndex < 0) { "Track video sudah didaftarkan." }
        videoTrackIndex = checkNotNull(muxer).addTrack(format)
        startMuxerWhenReady()
    }

    fun addAudioTrack(format: MediaFormat) {
        checkThread()
        checkAcceptingTracks()
        check(audioTrackIndex < 0) { "Track audio sudah didaftarkan." }
        audioTrackIndex = checkNotNull(muxer).addTrack(format)
        startMuxerWhenReady()
    }

    fun writeVideoSample(data: ByteArray, presentationTimeUs: Long, flags: Int = 0) {
        writeSample(Track.VIDEO, data, presentationTimeUs, flags)
    }

    fun writeAudioSample(data: ByteArray, presentationTimeUs: Long, flags: Int = 0) {
        writeSample(Track.AUDIO, data, presentationTimeUs, flags)
    }

    fun markVideoEndOfStream() {
        checkThread()
        check(state == State.STARTED) { "Muxer MP4 tidak sedang berjalan." }
        check(!videoEos) { "EOS video sudah diterima." }
        videoEos = true
    }

    fun markAudioEndOfStream() {
        checkThread()
        check(state == State.STARTED) { "Muxer MP4 tidak sedang berjalan." }
        check(!audioEos) { "EOS audio sudah diterima." }
        audioEos = true
    }

    /** Finalizes the MP4 only after both encoders have completed their streams. */
    fun finish() {
        checkThread()
        check(state == State.STARTED) { "Muxer MP4 tidak sedang berjalan." }
        try {
            check(videoTrackIndex >= 0 && audioTrackIndex >= 0) {
                "Format track video dan audio harus tersedia sebelum finalisasi."
            }
            check(videoEos && audioEos) {
                "Muxer menunggu EOS dari encoder video dan audio."
            }
            startMuxerWhenReady()
            check(pending.isEmpty()) { "Masih ada sampel audio/video yang belum ditulis." }
            check(samplesWritten > 0L) { "Tidak ada sampel audio/video untuk disimpan." }
            checkNotNull(muxer).stop()
            state = State.FINISHED
            release(deleteOutput = false)
        } catch (error: Exception) {
            state = State.FAILED
            release(deleteOutput = true)
            throw error
        }
    }

    /** Aborts export and deletes the incomplete MP4. */
    fun cancel() {
        checkThread()
        if (state == State.FINISHED || state == State.CANCELLED) return
        state = State.CANCELLED
        pending.clear()
        pendingBytes = 0L
        release(deleteOutput = true)
    }

    override fun close() {
        if (state == State.NEW) {
            state = State.CANCELLED
            return
        }
        if (ownerThreadId != null) checkThread()
        if (state == State.STARTED || state == State.FAILED) cancel()
    }

    /** Adapter that forwards AAC encoder output directly into this muxer. */
    fun audioOutput(): AacEncodedOutput = object : AacEncodedOutput {
        override fun onOutputFormat(format: MediaFormat) = addAudioTrack(format)

        override fun onEncodedSample(sample: AacEncodedSample) {
            if (sample.data.isNotEmpty()) {
                writeAudioSample(sample.data, sample.presentationTimeUs, sample.flags)
            }
        }

        override fun onEndOfStream() = markAudioEndOfStream()
    }

    private fun writeSample(track: Track, data: ByteArray, ptsUs: Long, flags: Int) {
        checkThread()
        check(state == State.STARTED) { "Muxer MP4 tidak sedang berjalan." }
        require(ptsUs >= 0L) { "Presentation timestamp tidak boleh negatif." }
        require(data.isNotEmpty()) { "Sampel encoded tidak boleh kosong." }
        check(if (track == Track.VIDEO) videoTrackIndex >= 0 else audioTrackIndex >= 0) {
            "Format track harus didaftarkan sebelum sampelnya dikirim."
        }
        check(!(if (track == Track.VIDEO) videoEos else audioEos)) {
            "Sampel tidak dapat dikirim setelah EOS track."
        }

        if (muxerStarted()) {
            writeSampleNow(track, data, ptsUs, flags)
            return
        }

        check(pending.size < maxBufferedSamples && pendingBytes + data.size <= maxBufferedBytes) {
            "Buffer awal muxer penuh; format track audio/video belum sama-sama tersedia."
        }
        pending.add(PendingSample(track, data.copyOf(), ptsUs, flags, sequence++))
        pendingBytes += data.size
    }

    private fun startMuxerWhenReady() {
        if (videoTrackIndex < 0 || audioTrackIndex < 0 || muxerStarted()) return
        check(state == State.STARTED)
        checkNotNull(muxer).start()
        muxerStartFlag = true
        while (pending.isNotEmpty()) {
            val sample = pending.remove()
            pendingBytes -= sample.data.size
            writeSampleNow(sample.track, sample.data, sample.presentationTimeUs, sample.flags)
        }
    }

    private fun muxerStarted(): Boolean = videoTrackIndex >= 0 && audioTrackIndex >= 0 && muxerStartFlag

    private var muxerStartFlag = false

    private fun writeSampleNow(track: Track, data: ByteArray, ptsUs: Long, flags: Int) {
        val origin = when (track) {
            Track.VIDEO -> videoTimestampOriginUs ?: ptsUs.also { videoTimestampOriginUs = it }
            Track.AUDIO -> audioTimestampOriginUs ?: ptsUs.also { audioTimestampOriginUs = it }
        }
        val previous = when (track) {
            Track.VIDEO -> lastVideoTimestampUs
            Track.AUDIO -> lastAudioTimestampUs
        }
        check(previous == null || ptsUs >= previous) {
            "Timestamp track $track harus meningkat secara monoton."
        }
        val relativePtsUs = ptsUs - origin
        check(relativePtsUs >= 0L) { "Timestamp relatif tidak boleh negatif." }
        when (track) {
            Track.VIDEO -> lastVideoTimestampUs = ptsUs
            Track.AUDIO -> lastAudioTimestampUs = ptsUs
        }
        val muxerFlags = flags and MediaCodec.BUFFER_FLAG_KEY_FRAME
        val info = MediaCodec.BufferInfo().apply {
            set(0, data.size, relativePtsUs, muxerFlags)
        }
        checkNotNull(muxer).writeSampleData(
            if (track == Track.VIDEO) videoTrackIndex else audioTrackIndex,
            ByteBuffer.wrap(data),
            info,
        )
        samplesWritten += 1L
    }

    private fun checkAcceptingTracks() {
        check(state == State.STARTED) { "Muxer MP4 belum dimulai atau sudah selesai." }
        check(!muxerStarted()) { "Track tidak dapat ditambahkan setelah muxer dimulai." }
    }

    private fun checkThread() {
        check(ownerThreadId == Thread.currentThread().id) {
            "Operasi MediaMuxer harus berjalan pada thread pemilik muxer."
        }
    }

    private fun release(deleteOutput: Boolean) {
        runCatching { muxer?.release() }
        muxer = null
        pending.clear()
        pendingBytes = 0L
        if (deleteOutput) runCatching { outputFile.delete() }
    }

    private companion object {
        const val DEFAULT_MAX_BUFFERED_SAMPLES = 64
        const val MAX_BUFFERED_SAMPLES = 4_096
        const val DEFAULT_MAX_BUFFERED_BYTES = 8L * 1024L * 1024L
        const val MAX_BUFFERED_BYTES = 64L * 1024L * 1024L
    }
}
