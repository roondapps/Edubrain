package com.edubrain.mobile.video

import com.edubrain.mobile.database.AssetEntity

enum class TimelineTrackType {
    SCENE,
    VISUAL,
    AUDIO,
    REFERENCE,
}

data class SceneTimelineSegment(
    val sceneIndex: Int,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
) {
    val durationMillis: Long get() = endMillis - startMillis
}

data class TimelineAssetClip(
    val id: String,
    val sceneIndex: Int,
    val assetId: String,
    val track: TimelineTrackType,
    val startMillis: Long,
    val endMillis: Long,
    val label: String,
)

data class TimelineIssue(
    val code: String,
    val message: String,
)

data class SceneTimelinePlan(
    val projectId: String,
    val durationMillis: Long,
    val scenes: List<SceneTimelineSegment>,
    val assetClips: List<TimelineAssetClip>,
    val issues: List<TimelineIssue>,
) {
    val isValid: Boolean get() = issues.isEmpty()
}

/**
 * Compiles storyboard scene durations and per-scene asset references into a
 * deterministic, contiguous timeline model. It does not render or decode media.
 */
class SceneTimelineEngine {
    fun compile(
        project: VideoProjectDraft,
        availableAssets: List<AssetEntity>,
    ): SceneTimelinePlan {
        val issues = mutableListOf<TimelineIssue>()
        val assetsById = availableAssets.associateBy { it.id }
        val sceneSegments = mutableListOf<SceneTimelineSegment>()
        val assetClips = mutableListOf<TimelineAssetClip>()
        val seenIndices = mutableSetOf<Int>()
        var cursor = 0L

        if (project.scenes.isEmpty()) {
            issues += TimelineIssue("NO_SCENES", "Proyek belum memiliki adegan.")
        }

        project.scenes.sortedBy { it.index }.forEach { scene ->
            if (scene.index <= 0) {
                issues += TimelineIssue("INVALID_SCENE_INDEX", "Nomor adegan harus lebih besar dari nol.")
            }
            if (!seenIndices.add(scene.index)) {
                issues += TimelineIssue("DUPLICATE_SCENE_INDEX", "Nomor adegan ${scene.index} digunakan lebih dari sekali.")
            }
            if (scene.durationSeconds <= 0) {
                issues += TimelineIssue("INVALID_SCENE_DURATION", "Durasi adegan ${scene.index} harus lebih besar dari nol.")
                return@forEach
            }

            val durationMillis = scene.durationSeconds.toLong() * MILLIS_PER_SECOND
            val end = cursor + durationMillis
            sceneSegments += SceneTimelineSegment(
                sceneIndex = scene.index,
                title = scene.title,
                startMillis = cursor,
                endMillis = end,
            )

            scene.assetIds.distinct().forEach { assetId ->
                val asset = assetsById[assetId]
                if (asset == null) {
                    issues += TimelineIssue(
                        "MISSING_ASSET",
                        "Aset $assetId pada adegan ${scene.index} tidak ditemukan di katalog.",
                    )
                } else {
                    val track = when (asset.type.uppercase()) {
                        "IMAGE", "VIDEO" -> TimelineTrackType.VISUAL
                        "AUDIO" -> TimelineTrackType.AUDIO
                        else -> TimelineTrackType.REFERENCE
                    }
                    assetClips += TimelineAssetClip(
                        id = "${project.id}:${scene.index}:$assetId",
                        sceneIndex = scene.index,
                        assetId = assetId,
                        track = track,
                        startMillis = cursor,
                        endMillis = end,
                        label = asset.name,
                    )
                }
            }
            cursor = end
        }

        return SceneTimelinePlan(
            projectId = project.id,
            durationMillis = cursor,
            scenes = sceneSegments,
            assetClips = assetClips,
            issues = issues.distinct(),
        )
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1_000L
    }
}
