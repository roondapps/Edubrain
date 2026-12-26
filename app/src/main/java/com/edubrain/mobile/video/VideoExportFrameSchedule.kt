package com.edubrain.mobile.video

/**
 * A deterministic, lazy frame schedule shared by video encoders and renderers.
 *
 * Timestamps are monotonic presentation timestamps in microseconds. Project
 * times are clamped to the final millisecond so a frame is never sampled past
 * the end of the timeline. The sequence is lazy to avoid allocating one object
 * per frame for long videos.
 */
data class VideoExportFrame(
    val index: Long,
    val presentationTimeUs: Long,
    val projectTimeMillis: Long,
    val sceneIndex: Int,
)

data class VideoExportFrameSchedule(
    val framesPerSecond: Int,
    val frameCount: Long,
    val durationMillis: Long,
) {
    fun frames(timeline: SceneTimelinePlan): Sequence<VideoExportFrame> = sequence {
        require(timeline.durationMillis == durationMillis) {
            "Jadwal ekspor dan timeline memiliki durasi berbeda."
        }
        require(timeline.scenes.isNotEmpty()) {
            "Timeline tidak memiliki adegan untuk dirender."
        }

        var sceneCursor = 0
        for (index in 0 until frameCount) {
            val timestampUs = index * MICROS_PER_SECOND / framesPerSecond
            val projectTimeMillis = (timestampUs / MICROS_PER_MILLI)
                .coerceAtMost((durationMillis - 1L).coerceAtLeast(0L))

            while (
                sceneCursor < timeline.scenes.lastIndex &&
                projectTimeMillis >= timeline.scenes[sceneCursor].endMillis
            ) {
                sceneCursor += 1
            }
            val scene = timeline.scenes[sceneCursor]
            yield(
                VideoExportFrame(
                    index = index,
                    presentationTimeUs = timestampUs,
                    projectTimeMillis = projectTimeMillis,
                    sceneIndex = scene.sceneIndex,
                ),
            )
        }
    }

    companion object {
        private const val MICROS_PER_SECOND = 1_000_000L
        private const val MICROS_PER_MILLI = 1_000L
        const val DEFAULT_MAX_FRAMES = 2_000_000L

        /**
         * Creates a bounded schedule. The upper bound prevents accidental
         * multi-hour exports from creating impractically large render jobs.
         */
        fun create(
            timeline: SceneTimelinePlan,
            framesPerSecond: Int,
            maxFrames: Long = DEFAULT_MAX_FRAMES,
        ): VideoExportFrameSchedule {
            require(framesPerSecond in SUPPORTED_FRAME_RATES) {
                "Frame rate harus 24, 30, atau 60 FPS."
            }
            require(timeline.durationMillis > 0L) {
                "Durasi timeline harus lebih besar dari nol."
            }
            require(timeline.scenes.isNotEmpty()) {
                "Timeline belum memiliki adegan."
            }
            require(maxFrames > 0L) { "Batas jumlah frame harus lebih besar dari nol." }

            val scaledDuration = try {
                Math.multiplyExact(timeline.durationMillis, framesPerSecond.toLong())
            } catch (_: ArithmeticException) {
                throw IllegalArgumentException("Durasi timeline terlalu besar untuk dijadwalkan.")
            }
            val frameCount = scaledDuration / MILLIS_PER_SECOND +
                if (scaledDuration % MILLIS_PER_SECOND == 0L) 0L else 1L
            require(frameCount <= maxFrames) {
                "Ekspor membutuhkan $frameCount frame; batas aman adalah $maxFrames."
            }
            return VideoExportFrameSchedule(
                framesPerSecond = framesPerSecond,
                frameCount = frameCount,
                durationMillis = timeline.durationMillis,
            )
        }

        private const val MILLIS_PER_SECOND = 1_000L
        private val SUPPORTED_FRAME_RATES = setOf(24, 30, 60)
    }
}
