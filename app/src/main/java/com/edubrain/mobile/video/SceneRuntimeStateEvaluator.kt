package com.edubrain.mobile.video

/**
 * Complete transform state for one render target at a project timestamp.
 * Values use neutral defaults so renderers can apply only animated properties.
 */
data class AnimatedTargetState(
    val targetId: String,
    val targetName: String,
    val sceneIndex: Int,
    val positionX: Double = 0.0,
    val positionY: Double = 0.0,
    val positionZ: Double = 0.0,
    val rotationX: Double = 0.0,
    val rotationY: Double = 0.0,
    val rotationZ: Double = 0.0,
    val scaleX: Double = 1.0,
    val scaleY: Double = 1.0,
    val scaleZ: Double = 1.0,
    val opacity: Double = 1.0,
)

/**
 * Adapts scalar keyframe samples into complete per-target transform states.
 * This is the renderer-facing boundary; it does not draw or decode media.
 */
class SceneRuntimeStateEvaluator(
    private val animationEngine: SceneAnimationEngine = SceneAnimationEngine(),
) {
    fun evaluate(plan: SceneAnimationPlan, timeMillis: Long): List<AnimatedTargetState> {
        val samples = animationEngine.sampleAt(plan, timeMillis)
        return samples
            .groupBy { it.targetId }
            .toSortedMap()
            .map { (targetId, targetSamples) ->
                val properties = targetSamples.associate { it.property to it.value }
                val first = targetSamples.first()
                AnimatedTargetState(
                    targetId = targetId,
                    targetName = first.targetName,
                    sceneIndex = first.sceneIndex,
                    positionX = properties[AnimationProperty.POSITION_X] ?: 0.0,
                    positionY = properties[AnimationProperty.POSITION_Y] ?: 0.0,
                    positionZ = properties[AnimationProperty.POSITION_Z] ?: 0.0,
                    rotationX = properties[AnimationProperty.ROTATION_X] ?: 0.0,
                    rotationY = properties[AnimationProperty.ROTATION_Y] ?: 0.0,
                    rotationZ = properties[AnimationProperty.ROTATION_Z] ?: 0.0,
                    scaleX = properties[AnimationProperty.SCALE_X] ?: 1.0,
                    scaleY = properties[AnimationProperty.SCALE_Y] ?: 1.0,
                    scaleZ = properties[AnimationProperty.SCALE_Z] ?: 1.0,
                    opacity = properties[AnimationProperty.OPACITY] ?: 1.0,
                )
            }
    }
}
