package com.edubrain.mobile.video

import java.io.Closeable

/**
 * VideoExportFrameSink that renders H.264 frames and feeds synchronized mixed
 * PCM chunks to the AAC encoder. Audio is advanced to each video frame boundary
 * so the muxer receives both tracks progressively rather than buffering a full
 * soundtrack in memory.
 */
class Mp4AvExportFrameSink(
    private val session: Mp4AvExportSession,
    private val renderer: VideoExportSurfaceRenderer,
    private val audioMixer: PcmAudioMixer,
    private val schedule: VideoExportFrameSchedule,
) : VideoExportFrameSink {
    private var started = false
    private var finished = false
    private var nextFrameIndex = 0L
    private var audioFramesSubmitted = 0L
    private val totalAudioFrames = AudioVideoFrameAlignment.totalAudioFrames(
        schedule.durationMillis,
        audioMixer.format.sampleRate,
    )

    init {
        require(schedule.frameCount > 0L) { "Jadwal ekspor tidak memiliki frame." }
        require(schedule.durationMillis > 0L) { "Durasi ekspor harus lebih besar dari nol." }
        require(session.audioSampleRate == audioMixer.format.sampleRate) {
            "Sample rate mixer harus sama dengan konfigurasi encoder AAC."
        }
        require(session.audioChannelCount == audioMixer.format.channelCount) {
            "Jumlah kanal mixer harus sama dengan konfigurasi encoder AAC."
        }
    }

    override fun begin() {
        check(!started) { "Sink ekspor hanya dapat dimulai satu kali." }
        session.start()
        started = true
    }

    override fun submit(frame: VideoExportFrame) {
        check(started && !finished) { "Sink ekspor belum dimulai atau sudah selesai." }
        check(frame.index == nextFrameIndex) {
            "Frame ekspor harus dikirim berurutan tanpa ada yang terlewat."
        }
        check(frame.index < schedule.frameCount) { "Frame berada di luar jadwal ekspor." }

        renderer.render(frame, session.videoInputSurface)
        session.drainVideoEncoder()
        feedAudioThrough(frame.index)
        nextFrameIndex += 1L
    }

    override fun finish() {
        check(started && !finished) { "Sink ekspor belum dimulai atau sudah selesai." }
        check(nextFrameIndex == schedule.frameCount) {
            "Tidak semua frame video sudah dikirim ke encoder."
        }
        feedAudioUntil(totalAudioFrames)
        try {
            closeRenderer()
            session.finish()
            finished = true
        } catch (error: Exception) {
            runCatching { session.cancel() }
            finished = true
            throw error
        }
    }

    override fun cancel() {
        if (!started || finished) return
        try {
            closeRenderer()
        } finally {
            session.cancel()
        }
        finished = true
    }

    private fun closeRenderer() {
        (renderer as? Closeable)?.close()
    }

    private fun unusedCancelCleanup() {
        try {
            session.cancel()
        } finally {
            finished = true
        }
    }

    private fun feedAudioThrough(frameIndex: Long) {
        val targetFrame = AudioVideoFrameAlignment.audioFramesThroughVideoFrame(
            frameIndex = frameIndex,
            schedule = schedule,
            sampleRate = audioMixer.format.sampleRate,
        )
        feedAudioUntil(targetFrame)
    }

    private fun feedAudioUntil(targetFrame: Long) {
        while (audioFramesSubmitted < targetFrame) {
            val chunkFrames = (targetFrame - audioFramesSubmitted)
                .coerceAtMost(minOf(MAX_AUDIO_CHUNK_FRAMES, audioMixer.maxChunkFrames).toLong())
                .toInt()
            val mixed = FloatArray(chunkFrames * audioMixer.format.channelCount)
            audioMixer.mixChunk(audioFramesSubmitted, chunkFrames, mixed)
            session.queueAudioPcm16(audioMixer.toPcm16(mixed))
            audioFramesSubmitted += chunkFrames
        }
    }

    private companion object {
        const val MAX_AUDIO_CHUNK_FRAMES = 8_192
    }
}
