package com.edubrain.mobile.video

import com.edubrain.mobile.database.AssetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioTimelineEngineTest {
    private val engine = AudioTimelineEngine()

    @Test
    fun compilesSceneLocalAudioIntoGlobalTimeline() {
        val project = VideoPromptPlanner(idFactory = { "audio-project" })
            .createDraft("Pembuka. Penutup.", requestedDurationSeconds = 10)
        val scenes = project.scenes.mapIndexed { index, scene ->
            scene.copy(
                durationSeconds = 5,
                audioClips = if (index == 0) listOf(
                    AudioClipDraft("clip-1", "audio-1", 1_000L, 500L, 3_500L, 0.7f, fadeInMillis = 500L, fadeOutMillis = 500L),
                ) else listOf(
                    AudioClipDraft("clip-2", "audio-1", 0L, 0L, 2_000L),
                ),
            )
        }
        val draft = project.copy(scenes = scenes)
        val assets = listOf(asset("audio-1", "AUDIO"))
        val scenePlan = SceneTimelineEngine().compile(draft, assets)

        val plan = engine.compile(draft, assets, scenePlan)

        assertTrue(plan.isValid)
        assertEquals(2, plan.clips.size)
        assertEquals(1_000L, plan.clips[0].timelineStartMillis)
        assertEquals(4_000L, plan.clips[0].timelineEndMillis)
        assertEquals(5_000L, plan.clips[1].timelineStartMillis)
        assertEquals(7_000L, plan.clips[1].timelineEndMillis)
        assertEquals(0.7f, plan.clips[0].volume)
        assertEquals(500L, plan.clips[0].fadeInMillis)
        assertEquals(500L, plan.clips[0].fadeOutMillis)
    }

    @Test
    fun rejectsAudioThatExceedsSceneBoundary() {
        val project = VideoPromptPlanner(idFactory = { "audio-overflow" })
            .createDraft("Adegan.", requestedDurationSeconds = 4)
        val draft = project.copy(
            scenes = listOf(project.scenes.first().copy(
                durationSeconds = 4,
                audioClips = listOf(AudioClipDraft("clip", "audio", 2_000L, 0L, 3_000L)),
            )),
        )
        val assets = listOf(asset("audio", "AUDIO"))
        val scenePlan = SceneTimelineEngine().compile(draft, assets)

        val plan = engine.compile(draft, assets, scenePlan)

        assertFalse(plan.isValid)
        assertTrue(plan.issues.any { it.code == "AUDIO_EXCEEDS_SCENE" })
    }

    @Test
    fun rejectsNonAudioAssetAndInvalidVolume() {
        val project = VideoPromptPlanner(idFactory = { "audio-invalid" })
            .createDraft("Adegan.", requestedDurationSeconds = 5)
        val draft = project.copy(
            scenes = listOf(project.scenes.first().copy(
                durationSeconds = 5,
                audioClips = listOf(
                    AudioClipDraft("wrong-type", "image", 0L, 0L, 1_000L),
                    AudioClipDraft("bad-volume", "audio", 0L, 0L, 1_000L, 1.5f),
                ),
            )),
        )
        val assets = listOf(asset("image", "IMAGE"), asset("audio", "AUDIO"))
        val scenePlan = SceneTimelineEngine().compile(draft, assets)

        val plan = engine.compile(draft, assets, scenePlan)

        assertFalse(plan.isValid)
        assertTrue(plan.issues.any { it.code == "INVALID_AUDIO_ASSET_TYPE" })
        assertTrue(plan.issues.any { it.code == "INVALID_AUDIO_VOLUME" })
    }

    @Test
    fun rejectsFadeDurationsLongerThanAudioClip() {
        val project = VideoPromptPlanner(idFactory = { "audio-fade-invalid" })
            .createDraft("Adegan.", requestedDurationSeconds = 5)
        val draft = project.copy(
            scenes = listOf(project.scenes.first().copy(
                durationSeconds = 5,
                audioClips = listOf(
                    AudioClipDraft(
                        id = "fade-overflow",
                        assetId = "audio",
                        sourceEndMillis = 2_000L,
                        fadeInMillis = 1_500L,
                        fadeOutMillis = 1_000L,
                    ),
                ),
            )),
        )
        val assets = listOf(asset("audio", "AUDIO"))
        val scenePlan = SceneTimelineEngine().compile(draft, assets)

        val plan = engine.compile(draft, assets, scenePlan)

        assertFalse(plan.isValid)
        assertTrue(plan.issues.any { it.code == "INVALID_AUDIO_FADE" })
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
