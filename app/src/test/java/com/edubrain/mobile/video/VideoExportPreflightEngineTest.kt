package com.edubrain.mobile.video

import com.edubrain.mobile.database.AssetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoExportPreflightEngineTest {
    private val engine = VideoExportPreflightEngine()

    @Test
    fun validProjectProducesStructurallyValidPreflight() {
        val project = VideoPromptPlanner(idFactory = { "export-ready" })
            .createDraft("Adegan visual.", requestedDurationSeconds = 5)
        val assets = listOf(asset("model", "MODEL", "/assets/character.glb"))
        // Keep this fixture to one five-second scene so the timeline duration
        // matches the requested duration asserted below.
        val draft = project.copy(
            scenes = listOf(
                project.scenes.first().copy(
                    durationSeconds = 5,
                    assetIds = setOf("model"),
                ),
            ),
        )
        val timeline = SceneTimelineEngine().compile(draft, assets)
        val animation = SceneAnimationEngine().compile(draft, timeline)
        val audio = AudioTimelineEngine().compile(draft, assets, timeline)

        val result = engine.compile(draft, assets, timeline, animation, audio)

        assertTrue(result.isStructurallyValid)
        assertEquals(5_000L, result.durationMillis)
        assertEquals(1280, result.settings.width)
        assertEquals(720, result.settings.height)
    }

    @Test
    fun missingVisualAssetIsWarningNotFatal() {
        val project = VideoPromptPlanner(idFactory = { "export-warning" })
            .createDraft("Adegan tanpa aset.", requestedDurationSeconds = 3)
        val timeline = SceneTimelineEngine().compile(project, emptyList())
        val animation = SceneAnimationEngine().compile(project, timeline)
        val audio = AudioTimelineEngine().compile(project, emptyList(), timeline)

        val result = engine.compile(project, emptyList(), timeline, animation, audio)

        assertTrue(result.isStructurallyValid)
        assertTrue(result.warnings.any { it.code == "SCENE_WITHOUT_VISUAL_ASSET" })
    }

    @Test
    fun invalidSettingsBlockPreflight() {
        val project = VideoPromptPlanner(idFactory = { "export-invalid" })
            .createDraft("Adegan.", requestedDurationSeconds = 3)
        val timeline = SceneTimelineEngine().compile(project, emptyList())
        val animation = SceneAnimationEngine().compile(project, timeline)
        val audio = AudioTimelineEngine().compile(project, emptyList(), timeline)

        val result = engine.compile(
            project, emptyList(), timeline, animation, audio,
            VideoExportSettings(aspectRatio = "4:3", height = 1440, framesPerSecond = 25),
        )

        assertFalse(result.isStructurallyValid)
        assertTrue(result.errors.any { it.code == "INVALID_ASPECT_RATIO" })
        assertTrue(result.errors.any { it.code == "UNSUPPORTED_RESOLUTION" })
        assertTrue(result.errors.any { it.code == "UNSUPPORTED_FRAME_RATE" })
    }

    @Test
    fun mismatchedProjectPlansAreRejected() {
        val project = VideoPromptPlanner(idFactory = { "export-owner" })
            .createDraft("Adegan.", requestedDurationSeconds = 3)
        val timeline = SceneTimelineEngine().compile(project, emptyList())
        val animation = SceneAnimationEngine().compile(project, timeline)
        val audio = AudioTimelineEngine().compile(project, emptyList(), timeline)
        val other = project.copy(id = "different-project")

        val result = engine.compile(other, emptyList(), timeline, animation, audio)

        assertFalse(result.isStructurallyValid)
        assertTrue(result.errors.any { it.code == "PROJECT_ID_MISMATCH" })
    }

    private fun asset(id: String, type: String, path: String) = AssetEntity(
        id = id,
        name = id,
        type = type,
        filePath = path,
        characterId = null,
        tags = "",
        notes = "",
        createdAt = 1L,
        updatedAt = 1L,
    )
}
