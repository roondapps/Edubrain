package com.edubrain.mobile.video

import android.view.Surface

/**
 * Receives one deterministic export frame at a time. Implementations must render
 * synchronously: when submit returns, the frame must have been submitted to the
 * encoder input surface with its scheduled presentation timestamp.
 */
interface VideoExportFrameSink {
    fun begin()
    fun submit(frame: VideoExportFrame)
    fun finish()
    fun cancel()
}

/** Progress snapshot for long-running video export jobs. */
data class VideoExportProgress(
    val completedFrames: Long,
    val totalFrames: Long,
) {
    val fraction: Float
        get() = if (totalFrames <= 0L) 0f else completedFrames.toFloat() / totalFrames.toFloat()
}

/** Summary returned after every scheduled frame has been accepted and the sink finalized. */
data class VideoExportResult(
    val framesWritten: Long,
    val durationMillis: Long,
    val framesPerSecond: Int,
)

/**
 * Executes a frame schedule against a sink without allocating a frame list.
 *
 * The pipeline owns cancellation and sink cleanup. A renderer/encoder adapter
 * owns actual GPU rendering and codec submission. This separation keeps the
 * scheduling and failure behavior testable on the JVM.
 */
class VideoExportPipeline {
    fun export(
        timeline: SceneTimelinePlan,
        schedule: VideoExportFrameSchedule,
        sink: VideoExportFrameSink,
        isCancelled: () -> Boolean = { false },
        onProgress: (VideoExportProgress) -> Unit = {},
    ): VideoExportResult {
        require(schedule.frameCount > 0L) { "Jadwal ekspor tidak memiliki frame." }
        require(schedule.durationMillis == timeline.durationMillis) {
            "Durasi jadwal ekspor tidak sama dengan durasi timeline."
        }

        var sinkStarted = false
        var completed = false
        var submittedFrames = 0L
        try {
            if (isCancelled()) throw java.util.concurrent.CancellationException("Ekspor dibatalkan.")
            sink.begin()
            sinkStarted = true
            onProgress(VideoExportProgress(0L, schedule.frameCount))

            for (frame in schedule.frames(timeline)) {
                if (isCancelled()) {
                    throw java.util.concurrent.CancellationException("Ekspor dibatalkan.")
                }
                sink.submit(frame)
                submittedFrames += 1L
                onProgress(VideoExportProgress(submittedFrames, schedule.frameCount))
            }

            check(submittedFrames == schedule.frameCount) {
                "Jumlah frame yang dikirim tidak sesuai dengan jadwal ekspor."
            }
            if (isCancelled()) throw java.util.concurrent.CancellationException("Ekspor dibatalkan.")
            sink.finish()
            completed = true
            return VideoExportResult(
                framesWritten = submittedFrames,
                durationMillis = timeline.durationMillis,
                framesPerSecond = schedule.framesPerSecond,
            )
        } finally {
            if (sinkStarted && !completed) {
                runCatching { sink.cancel() }
            }
        }
    }
}

/**
 * Connects the deterministic frame pipeline to the Android H.264 surface encoder.
 *
 * The renderer must draw each frame to the supplied MediaCodec surface and set
 * EGL_ANDROID_presentation_time to frame.presentationTimeUs * 1,000 nanoseconds
 * before swapping the EGL surface. The renderer is called on the encoder owner
 * thread, matching MediaCodec's thread contract.
 */
fun interface VideoExportSurfaceRenderer {
    fun render(frame: VideoExportFrame, outputSurface: Surface)
}

class Mp4SurfaceEncoderFrameSink(
    private val encoder: Mp4SurfaceEncoder,
    private val renderer: VideoExportSurfaceRenderer,
) : VideoExportFrameSink {
    private var outputSurface: Surface? = null
    private var started = false
    private var finished = false

    override fun begin() {
        check(!started) { "Sink ekspor hanya dapat dimulai satu kali." }
        outputSurface = encoder.start()
        started = true
    }

    override fun submit(frame: VideoExportFrame) {
        check(started && !finished) { "Sink ekspor belum dimulai atau sudah selesai." }
        renderer.render(frame, checkNotNull(outputSurface))
        encoder.drainEncoder()
    }

    override fun finish() {
        check(started && !finished) { "Sink ekspor belum dimulai atau sudah selesai." }
        encoder.finish()
        finished = true
        outputSurface = null
    }

    override fun cancel() {
        if (!started || finished) return
        try {
            encoder.cancel()
        } finally {
            outputSurface = null
            finished = true
        }
    }
}
