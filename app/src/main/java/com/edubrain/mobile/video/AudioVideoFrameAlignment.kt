package com.edubrain.mobile.video

/** Converts video-frame boundaries into exact cumulative PCM frame positions. */
object AudioVideoFrameAlignment {
    fun totalAudioFrames(durationMillis: Long, sampleRate: Int): Long {
        require(durationMillis > 0L) { "Durasi audio harus lebih besar dari nol." }
        require(sampleRate in 8_000..96_000) { "Sample rate AAC harus 8 kHz sampai 96 kHz." }
        return ceilDivide(durationMillis * sampleRate, MILLIS_PER_SECOND)
    }

    fun audioFramesThroughVideoFrame(
        frameIndex: Long,
        schedule: VideoExportFrameSchedule,
        sampleRate: Int,
    ): Long {
        require(frameIndex in 0 until schedule.frameCount) {
            "Indeks frame berada di luar jadwal ekspor."
        }
        val total = totalAudioFrames(schedule.durationMillis, sampleRate)
        if (frameIndex == schedule.frameCount - 1L) return total
        return ceilDivide(
            (frameIndex + 1L) * sampleRate,
            schedule.framesPerSecond.toLong(),
        ).coerceAtMost(total)
    }

    private fun ceilDivide(value: Long, divisor: Long): Long =
        value / divisor + if (value % divisor == 0L) 0L else 1L

    private const val MILLIS_PER_SECOND = 1_000L
}
