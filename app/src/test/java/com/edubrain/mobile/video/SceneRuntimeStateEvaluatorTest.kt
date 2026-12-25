package com.edubrain.mobile.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneRuntimeStateEvaluatorTest {
    private val evaluator = SceneRuntimeStateEvaluator()

    @Test
    fun combinesAnimatedPropertiesIntoOneTargetState() {
        val plan = plan(
            track("character-1", AnimationProperty.POSITION_X, 4.0),
            track("character-1", AnimationProperty.POSITION_Y, -2.0),
            track("character-1", AnimationProperty.SCALE_X, 1.5),
            track("character-1", AnimationProperty.OPACITY, 0.4),
        )

        val state = evaluator.evaluate(plan, 500L).single()

        assertEquals("character-1", state.targetId)
        assertEquals(4.0, state.positionX, 0.0001)
        assertEquals(-2.0, state.positionY, 0.0001)
        assertEquals(1.5, state.scaleX, 0.0001)
        assertEquals(1.0, state.scaleY, 0.0001)
        assertEquals(0.4, state.opacity, 0.0001)
    }

    @Test
    fun keepsTargetsSeparateAndUsesNeutralDefaults() {
        val plan = plan(
            track("camera", AnimationProperty.ROTATION_Z, 30.0, sceneIndex = 1),
            track("character", AnimationProperty.POSITION_Z, 8.0, sceneIndex = 1),
        )

        val states = evaluator.evaluate(plan, 500L).associateBy { it.targetId }

        assertEquals(2, states.size)
        assertEquals(30.0, states.getValue("camera").rotationZ, 0.0001)
        assertEquals(0.0, states.getValue("camera").positionX, 0.0001)
        assertEquals(8.0, states.getValue("character").positionZ, 0.0001)
        assertEquals(1.0, states.getValue("character").scaleZ, 0.0001)
        assertTrue(states.values.all { it.sceneIndex == 1 })
    }

    private fun plan(vararg tracks: CompiledAnimationTrack) = SceneAnimationPlan(
        projectId = "runtime-state-test",
        durationMillis = 1_000L,
        tracks = tracks.toList(),
        issues = emptyList(),
    )

    private fun track(
        targetId: String,
        property: AnimationProperty,
        value: Double,
        sceneIndex: Int = 1,
    ) = CompiledAnimationTrack(
        id = "$targetId-${property.name}",
        sceneIndex = sceneIndex,
        targetId = targetId,
        targetName = targetId,
        property = property,
        keyframes = listOf(
            CompiledAnimationKeyframe(0L, value, KeyframeInterpolation.LINEAR),
            CompiledAnimationKeyframe(1_000L, value, KeyframeInterpolation.LINEAR),
        ),
    )
}
