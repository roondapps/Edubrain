package com.edubrain.mobile.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPromptPlannerTest {
    @Test
    fun createsStoryboardFromMultiSentencePrompt() {
        val planner = VideoPromptPlanner(idFactory = { "video-1" })
        val draft = planner.createDraft(
            "Buat video edukasi bisnis 3D. Jelaskan cara mengatur modal usaha. Berikan contoh sederhana.",
            requestedDurationSeconds = 90,
            aspectRatio = "16:9",
        )

        assertEquals("video-1", draft.id)
        assertEquals(VideoVisualStyle.THREE_D_ANIMATION, draft.visualStyle)
        assertEquals(3, draft.scenes.size)
        assertEquals(90, draft.totalSceneDurationSeconds)
        assertEquals("16:9", draft.aspectRatio)
        assertEquals(VideoRenderStatus.STORYBOARD_READY, draft.renderStatus)
        assertTrue(draft.scenes.first().requiredAssets.contains("character"))
    }

    @Test
    fun detectsDurationAndVerticalAspectRatio() {
        val draft = VideoPromptPlanner().createDraft(
            "Buat video animasi 2D selama 2 menit tentang menabung.",
            aspectRatio = "9:16",
        )

        assertEquals(120, draft.targetDurationSeconds)
        assertEquals(120, draft.totalSceneDurationSeconds)
        assertEquals(VideoVisualStyle.TWO_D_ANIMATION, draft.visualStyle)
        assertEquals("9:16", draft.aspectRatio)
    }

    @Test
    fun clampsDurationToSupportedRange() {
        val short = VideoPromptPlanner().createDraft("Video edukasi", requestedDurationSeconds = 1)
        val long = VideoPromptPlanner().createDraft("Video edukasi", requestedDurationSeconds = 900)

        assertEquals(15, short.targetDurationSeconds)
        assertEquals(600, long.targetDurationSeconds)
    }

    @Test
    fun rejectsEmptyPromptAndUnsupportedAspectRatio() {
        val planner = VideoPromptPlanner()

        val emptyRejected = runCatching { planner.createDraft("   ") }.isFailure
        val ratioRejected = runCatching {
            planner.createDraft("Buat video", aspectRatio = "4:3")
        }.isFailure

        assertTrue(emptyRejected)
        assertTrue(ratioRejected)
    }

    @Test
    fun neverCreatesMoreThanConfiguredMaximumScenes() {
        val planner = VideoPromptPlanner(maximumScenes = 2)
        val draft = planner.createDraft("Satu. Dua. Tiga. Empat.")

        assertEquals(2, draft.scenes.size)
        assertFalse(draft.scenes.any { it.narration == "Tiga." })
    }
}
