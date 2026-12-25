package com.edubrain.mobile.video

import com.edubrain.mobile.database.AssetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneTimelineEngineTest {
    private val engine = SceneTimelineEngine()

    @Test
    fun compilesContiguousSceneRangesAndTypedAssetClips() {
        val draft = VideoPromptPlanner(idFactory = { "project-1" })
            .createDraft("Pembuka. Penutup.", requestedDurationSeconds = 8)
        val project = draft.copy(
            scenes = draft.scenes.mapIndexed { index, scene ->
                when (index) {
                    0 -> scene.copy(durationSeconds = 5, assetIds = setOf("image-1", "audio-1"))
                    else -> scene.copy(durationSeconds = 3, assetIds = setOf("video-1"))
                }
            },
        )
        val assets = listOf(
            asset("image-1", "IMAGE"),
            asset("audio-1", "AUDIO"),
            asset("video-1", "VIDEO"),
        )

        val plan = engine.compile(project, assets)

        assertTrue(plan.isValid)
        assertEquals(8_000L, plan.durationMillis)
        assertEquals(0L, plan.scenes[0].startMillis)
        assertEquals(5_000L, plan.scenes[0].endMillis)
        assertEquals(5_000L, plan.scenes[1].startMillis)
        assertEquals(8_000L, plan.scenes[1].endMillis)
        assertEquals(
            setOf(TimelineTrackType.VISUAL, TimelineTrackType.AUDIO),
            plan.assetClips.filter { it.sceneIndex == 1 }.map { it.track }.toSet(),
        )
        assertEquals(TimelineTrackType.VISUAL, plan.assetClips.last().track)
    }

    @Test
    fun reportsMissingSceneAssetWithoutBreakingTimelineCompilation() {
        val draft = VideoPromptPlanner(idFactory = { "project-2" })
            .createDraft("Adegan tunggal.", requestedDurationSeconds = 4)
        val project = draft.copy(
            scenes = listOf(draft.scenes.first().copy(
                durationSeconds = 4,
                assetIds = setOf("deleted-asset"),
            )),
        )

        val plan = engine.compile(project, emptyList())

        assertFalse(plan.isValid)
        assertEquals(4_000L, plan.durationMillis)
        assertTrue(plan.issues.any { it.code == "MISSING_ASSET" })
        assertTrue(plan.assetClips.isEmpty())
    }

    @Test
    fun reportsNonPositiveSceneDuration() {
        val draft = VideoPromptPlanner(idFactory = { "project-3" })
            .createDraft("Adegan pertama. Adegan kedua.", requestedDurationSeconds = 10)
        val project = draft.copy(
            scenes = draft.scenes.mapIndexed { index, scene ->
                if (index == 0) scene.copy(durationSeconds = 0) else scene
            },
        )

        val plan = engine.compile(project, emptyList())

        assertFalse(plan.isValid)
        assertTrue(plan.issues.any { it.code == "INVALID_SCENE_DURATION" })
    }

    private fun asset(id: String, type: String) = AssetEntity(
        id = id,
        name = id,
        type = type,
        filePath = "/data/user/0/app/files/assets/$id",
        characterId = null,
        tags = "",
        notes = "",
        createdAt = 1L,
        updatedAt = 1L,
    )
}
