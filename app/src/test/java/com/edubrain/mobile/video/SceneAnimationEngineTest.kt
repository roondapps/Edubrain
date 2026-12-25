package com.edubrain.mobile.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneAnimationEngineTest {
    private val timelineEngine = SceneTimelineEngine()
    private val animationEngine = SceneAnimationEngine()

    @Test
    fun compilesSceneLocalKeyframesIntoProjectClockAndSamplesLinearValues() {
        val draft = VideoPromptPlanner(idFactory = { "animation-project" })
            .createDraft("Adegan pertama. Adegan kedua.", requestedDurationSeconds = 8)
        val project = draft.copy(
            scenes = draft.scenes.mapIndexed { index, scene ->
                if (index == 0) {
                    scene.copy(
                        durationSeconds = 3,
                        animationTracks = listOf(
                            track(
                                property = AnimationProperty.POSITION_X,
                                frames = listOf(
                                    AnimationKeyframe(0L, 0.0),
                                    AnimationKeyframe(3_000L, 30.0),
                                ),
                            ),
                        ),
                    )
                } else {
                    scene.copy(durationSeconds = 5)
                }
            },
        )
        val timeline = timelineEngine.compile(project, emptyList())

        val plan = animationEngine.compile(project, timeline)

        assertTrue(plan.isValid)
        assertEquals(3_000L, plan.tracks.single().keyframes.last().timeMillis)
        assertEquals(15.0, animationEngine.sampleAt(plan, 1_500L).single().value, 0.0001)
        assertEquals(30.0, animationEngine.sampleAt(plan, 9_000L).single().value, 0.0001)
    }

    @Test
    fun supportsHoldAndEaseInOutInterpolation() {
        val draft = VideoPromptPlanner(idFactory = { "interpolation-project" })
            .createDraft("Adegan tunggal.", requestedDurationSeconds = 4)
        val scene = draft.scenes.first().copy(
            durationSeconds = 4,
            animationTracks = listOf(
                track(
                    id = "hold",
                    property = AnimationProperty.OPACITY,
                    frames = listOf(
                        AnimationKeyframe(0L, 0.0, KeyframeInterpolation.HOLD),
                        AnimationKeyframe(2_000L, 1.0),
                    ),
                ),
                track(
                    id = "ease",
                    property = AnimationProperty.POSITION_Y,
                    frames = listOf(
                        AnimationKeyframe(0L, 0.0, KeyframeInterpolation.EASE_IN_OUT),
                        AnimationKeyframe(4_000L, 10.0),
                    ),
                ),
            ),
        )
        val project = draft.copy(scenes = listOf(scene))
        val plan = animationEngine.compile(project, timelineEngine.compile(project, emptyList()))

        val values = animationEngine.sampleAt(plan, 1_000L).associate { it.trackId to it.value }

        assertEquals(0.0, values["hold"]!!, 0.0001)
        assertEquals(1.5625, values["ease"]!!, 0.0001)
    }

    @Test
    fun reportsOutOfRangeAndDuplicateKeyframes() {
        val draft = VideoPromptPlanner(idFactory = { "invalid-animation" })
            .createDraft("Adegan tunggal.", requestedDurationSeconds = 2)
        val scene = draft.scenes.first().copy(
            durationSeconds = 2,
            animationTracks = listOf(
                track(
                    frames = listOf(
                        AnimationKeyframe(1_000L, 0.0),
                        AnimationKeyframe(1_000L, 1.0),
                        AnimationKeyframe(3_000L, 2.0),
                    ),
                ),
            ),
        )
        val project = draft.copy(scenes = listOf(scene))

        val plan = animationEngine.compile(project, timelineEngine.compile(project, emptyList()))

        assertFalse(plan.isValid)
        assertTrue(plan.issues.any { it.code == "DUPLICATE_KEYFRAME_TIME" })
        assertTrue(plan.issues.any { it.code == "KEYFRAME_OUT_OF_RANGE" })
    }

    @Test
    fun clampsSamplingToProjectDurationAndHandlesEmptyTrack() {
        val draft = VideoPromptPlanner(idFactory = { "clamp-project" })
            .createDraft("Adegan tunggal.", requestedDurationSeconds = 2)
        val scene = draft.scenes.first().copy(
            durationSeconds = 2,
            animationTracks = listOf(
                track(frames = listOf(AnimationKeyframe(500L, 7.0))),
            ),
        )
        val project = draft.copy(scenes = listOf(scene))
        val plan = animationEngine.compile(project, timelineEngine.compile(project, emptyList()))

        assertEquals(7.0, animationEngine.sampleAt(plan, Long.MAX_VALUE).single().value, 0.0001)
        assertTrue(animationEngine.sampleAt(plan, Long.MIN_VALUE).isNotEmpty())
    }

    private fun track(
        id: String = "track-1",
        property: AnimationProperty = AnimationProperty.POSITION_X,
        frames: List<AnimationKeyframe>,
    ) = SceneAnimationTrack(
        id = id,
        targetId = "camera",
        targetName = "Kamera",
        property = property,
        keyframes = frames,
    )
}
