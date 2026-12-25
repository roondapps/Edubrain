package com.edubrain.mobile.video

data class CompiledAnimationKeyframe(
    val timeMillis: Long,
    val value: Double,
    val interpolation: KeyframeInterpolation,
)

data class CompiledAnimationTrack(
    val id: String,
    val sceneIndex: Int,
    val targetId: String,
    val targetName: String,
    val property: AnimationProperty,
    val keyframes: List<CompiledAnimationKeyframe>,
)

data class AnimationEngineIssue(
    val code: String,
    val message: String,
)

data class SceneAnimationPlan(
    val projectId: String,
    val durationMillis: Long,
    val tracks: List<CompiledAnimationTrack>,
    val issues: List<AnimationEngineIssue>,
) {
    val isValid: Boolean get() = issues.isEmpty()
}

data class AnimatedPropertyValue(
    val trackId: String,
    val sceneIndex: Int,
    val targetId: String,
    val targetName: String,
    val property: AnimationProperty,
    val value: Double,
)

/**
 * Converts scene-local keyframes to a project-wide clock and evaluates
 * deterministic property samples. Rendering is intentionally handled elsewhere.
 */
class SceneAnimationEngine {
    fun compile(
        project: VideoProjectDraft,
        timeline: SceneTimelinePlan,
    ): SceneAnimationPlan {
        val issues = mutableListOf<AnimationEngineIssue>()
        val segmentsByIndex = timeline.scenes.associateBy { it.sceneIndex }
        val tracks = mutableListOf<CompiledAnimationTrack>()

        project.scenes.sortedBy { it.index }.forEach { scene ->
            val segment = segmentsByIndex[scene.index]
            if (segment == null) {
                if (scene.animationTracks.isNotEmpty()) {
                    issues += AnimationEngineIssue(
                        "MISSING_SCENE_TIMING",
                        "Adegan ${scene.index} tidak memiliki rentang waktu yang valid.",
                    )
                }
                return@forEach
            }

            scene.animationTracks.forEach { track ->
                if (track.targetId.isBlank()) {
                    issues += AnimationEngineIssue(
                        "EMPTY_ANIMATION_TARGET",
                        "Track ${track.id} pada adegan ${scene.index} tidak memiliki target.",
                    )
                }
                if (track.keyframes.isEmpty()) {
                    issues += AnimationEngineIssue(
                        "EMPTY_KEYFRAME_TRACK",
                        "Track ${track.id} pada adegan ${scene.index} belum memiliki keyframe.",
                    )
                    return@forEach
                }

                val durationMillis = segment.durationMillis
                track.keyframes.forEach { keyframe ->
                    if (keyframe.timeMillis !in 0L..durationMillis) {
                        issues += AnimationEngineIssue(
                            "KEYFRAME_OUT_OF_RANGE",
                            "Keyframe ${keyframe.timeMillis} ms pada track ${track.id} berada di luar durasi adegan.",
                        )
                    }
                    if (!keyframe.value.isFinite()) {
                        issues += AnimationEngineIssue(
                            "NON_FINITE_KEYFRAME_VALUE",
                            "Track ${track.id} memiliki nilai keyframe yang tidak valid.",
                        )
                    }
                }

                val validFrames = track.keyframes
                    .filter { it.timeMillis in 0L..durationMillis && it.value.isFinite() }
                    .sortedBy { it.timeMillis }
                if (validFrames.map { it.timeMillis }.distinct().size != validFrames.size) {
                    issues += AnimationEngineIssue(
                        "DUPLICATE_KEYFRAME_TIME",
                        "Track ${track.id} memiliki lebih dari satu keyframe pada waktu yang sama.",
                    )
                }
                val uniqueFrames = validFrames
                    .groupBy { it.timeMillis }
                    .toSortedMap()
                    .values
                    .map { framesAtTime -> framesAtTime.last() }

                if (uniqueFrames.isNotEmpty()) {
                    tracks += CompiledAnimationTrack(
                        id = track.id,
                        sceneIndex = scene.index,
                        targetId = track.targetId,
                        targetName = track.targetName,
                        property = track.property,
                        keyframes = uniqueFrames.map { frame ->
                            CompiledAnimationKeyframe(
                                timeMillis = segment.startMillis + frame.timeMillis,
                                value = frame.value,
                                interpolation = frame.interpolation,
                            )
                        },
                    )
                }
            }
        }

        return SceneAnimationPlan(
            projectId = project.id,
            durationMillis = timeline.durationMillis,
            tracks = tracks,
            issues = issues.distinct(),
        )
    }

    fun sampleAt(plan: SceneAnimationPlan, timeMillis: Long): List<AnimatedPropertyValue> {
        val time = timeMillis.coerceIn(0L, plan.durationMillis)
        return plan.tracks.mapNotNull { track ->
            val frames = track.keyframes
            if (frames.isEmpty()) return@mapNotNull null
            val value = when {
                time <= frames.first().timeMillis -> frames.first().value
                time >= frames.last().timeMillis -> frames.last().value
                else -> {
                    val rightIndex = frames.indexOfFirst { it.timeMillis >= time }
                    val left = frames[rightIndex - 1]
                    val right = frames[rightIndex]
                    val span = (right.timeMillis - left.timeMillis).toDouble()
                    val rawProgress = (time - left.timeMillis) / span
                    val progress = when (left.interpolation) {
                        KeyframeInterpolation.HOLD -> 0.0
                        KeyframeInterpolation.LINEAR -> rawProgress
                        KeyframeInterpolation.EASE_IN_OUT -> {
                            rawProgress * rawProgress * (3.0 - 2.0 * rawProgress)
                        }
                    }
                    left.value + (right.value - left.value) * progress
                }
            }
            AnimatedPropertyValue(
                trackId = track.id,
                sceneIndex = track.sceneIndex,
                targetId = track.targetId,
                targetName = track.targetName,
                property = track.property,
                value = value,
            )
        }
    }
}
