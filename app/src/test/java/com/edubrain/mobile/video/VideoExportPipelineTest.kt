package com.edubrain.mobile.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.concurrent.CancellationException

class VideoExportPipelineTest {
    @Test
    fun streamsFramesInOrderAndReportsProgress() {
        val timeline = timeline()
        val schedule = VideoExportFrameSchedule.create(timeline, 24)
        val sink = RecordingSink()
        val progress = mutableListOf<VideoExportProgress>()

        val result = VideoExportPipeline().export(
            timeline = timeline,
            schedule = schedule,
            sink = sink,
            onProgress = progress::add,
        )

        assertEquals(24L, result.framesWritten)
        assertEquals(1_000L, result.durationMillis)
        assertEquals(24, result.framesPerSecond)
        assertEquals((0L until 24L).toList(), sink.frames.map { it.index })
        assertEquals(25, progress.size)
        assertEquals(0f, progress.first().fraction)
        assertEquals(1f, progress.last().fraction)
        assertEquals(1, sink.finishCalls)
        assertEquals(0, sink.cancelCalls)
    }

    @Test
    fun cancellationBeforeStartDoesNotStartOrCancelSink() {
        val sink = RecordingSink()

        assertThrows(CancellationException::class.java) {
            VideoExportPipeline().export(
                timeline = timeline(),
                schedule = VideoExportFrameSchedule.create(timeline(), 30),
                sink = sink,
                isCancelled = { true },
            )
        }

        assertEquals(0, sink.beginCalls)
        assertEquals(0, sink.cancelCalls)
    }

    @Test
    fun cancellationDuringExportCancelsStartedSink() {
        val sink = RecordingSink()
        var checks = 0

        assertThrows(CancellationException::class.java) {
            VideoExportPipeline().export(
                timeline = timeline(),
                schedule = VideoExportFrameSchedule.create(timeline(), 24),
                sink = sink,
                isCancelled = { ++checks >= 5 },
            )
        }

        assertEquals(1, sink.beginCalls)
        assertEquals(1, sink.cancelCalls)
        assertEquals(0, sink.finishCalls)
        assertEquals(3, sink.frames.size)
    }

    @Test
    fun sinkFailureTriggersCleanupAndIsPropagated() {
        val sink = RecordingSink(failAtFrame = 2)

        assertThrows(IllegalStateException::class.java) {
            VideoExportPipeline().export(
                timeline = timeline(),
                schedule = VideoExportFrameSchedule.create(timeline(), 24),
                sink = sink,
            )
        }

        assertEquals(1, sink.cancelCalls)
        assertEquals(0, sink.finishCalls)
    }

    @Test
    fun rejectsScheduleForDifferentTimelineDuration() {
        val sink = RecordingSink()
        val schedule = VideoExportFrameSchedule.create(timeline(), 24)
        val otherTimeline = timeline(durationMillis = 2_000L)

        assertThrows(IllegalArgumentException::class.java) {
            VideoExportPipeline().export(otherTimeline, schedule, sink)
        }

        assertEquals(0, sink.beginCalls)
    }

    private fun timeline(durationMillis: Long = 1_000L) = SceneTimelinePlan(
        projectId = "pipeline-test",
        durationMillis = durationMillis,
        scenes = listOf(
            SceneTimelineSegment(
                sceneIndex = 1,
                title = "Adegan 1",
                startMillis = 0L,
                endMillis = durationMillis,
            ),
        ),
        assetClips = emptyList(),
        issues = emptyList(),
    )

    private class RecordingSink(
        private val failAtFrame: Long? = null,
    ) : VideoExportFrameSink {
        val frames = mutableListOf<VideoExportFrame>()
        var beginCalls = 0
        var finishCalls = 0
        var cancelCalls = 0

        override fun begin() {
            beginCalls += 1
        }

        override fun submit(frame: VideoExportFrame) {
            if (frame.index == failAtFrame) error("Simulated render failure.")
            frames += frame
        }

        override fun finish() {
            finishCalls += 1
        }

        override fun cancel() {
            cancelCalls += 1
        }
    }
}
