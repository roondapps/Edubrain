package com.edubrain.mobile.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class VideoExportFrameScheduleTest {
    @Test
    fun createsMonotonicPresentationTimestamps() {
        val timeline = timeline(
            durationMillis = 1_000L,
            scenes = listOf(scene(1, 0L, 1_000L)),
        )

        val schedule = VideoExportFrameSchedule.create(timeline, 24)
        val frames = schedule.frames(timeline).toList()

        assertEquals(24L, schedule.frameCount)
        assertEquals(24, frames.size)
        assertEquals(0L, frames.first().presentationTimeUs)
        assertEquals(958_333L, frames.last().presentationTimeUs)
        assertEquals(true, frames.zipWithNext().all { (a, b) ->
            b.presentationTimeUs > a.presentationTimeUs
        })
    }

    @Test
    fun switchesSceneAtExactTimelineBoundary() {
        val timeline = timeline(
            durationMillis = 2_000L,
            scenes = listOf(
                scene(1, 0L, 1_000L),
                scene(2, 1_000L, 2_000L),
            ),
        )

        val frames = VideoExportFrameSchedule.create(timeline, 30).frames(timeline).toList()

        assertEquals(1, frames[29].sceneIndex)
        assertEquals(2, frames[30].sceneIndex)
        assertEquals(1_000L, frames[30].projectTimeMillis)
    }

    @Test
    fun roundsUpPartialFinalFrameWithoutSamplingPastTimeline() {
        val timeline = timeline(
            durationMillis = 1_001L,
            scenes = listOf(scene(7, 0L, 1_001L)),
        )

        val frames = VideoExportFrameSchedule.create(timeline, 24).frames(timeline).toList()

        assertEquals(25, frames.size)
        assertEquals(1_000L, frames.last().projectTimeMillis)
    }

    @Test
    fun rejectsUnsupportedFrameRateAndOversizedSchedule() {
        val timeline = timeline(
            durationMillis = 10_000L,
            scenes = listOf(scene(1, 0L, 10_000L)),
        )

        assertThrows(IllegalArgumentException::class.java) {
            VideoExportFrameSchedule.create(timeline, 25)
        }
        assertThrows(IllegalArgumentException::class.java) {
            VideoExportFrameSchedule.create(timeline, 60, maxFrames = 100)
        }
    }

    @Test
    fun rejectsEmptyTimeline() {
        val timeline = timeline(durationMillis = 0L, scenes = emptyList())

        assertThrows(IllegalArgumentException::class.java) {
            VideoExportFrameSchedule.create(timeline, 30)
        }
    }

    private fun timeline(
        durationMillis: Long,
        scenes: List<SceneTimelineSegment>,
    ) = SceneTimelinePlan(
        projectId = "schedule-test",
        durationMillis = durationMillis,
        scenes = scenes,
        assetClips = emptyList(),
        issues = emptyList(),
    )

    private fun scene(index: Int, start: Long, end: Long) = SceneTimelineSegment(
        sceneIndex = index,
        title = "Adegan $index",
        startMillis = start,
        endMillis = end,
    )
}
