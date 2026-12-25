package com.edubrain.mobile.video

import com.edubrain.mobile.database.AssetEntity

data class AudioTimelineClip(
    val id: String,
    val sceneIndex: Int,
    val assetId: String,
    val label: String,
    val timelineStartMillis: Long,
    val timelineEndMillis: Long,
    val sourceStartMillis: Long,
    val sourceEndMillis: Long,
    val volume: Float,
    val muted: Boolean,
    val fadeInMillis: Long,
    val fadeOutMillis: Long,
) {
    val durationMillis: Long get() = timelineEndMillis - timelineStartMillis
}

data class AudioTimelineIssue(val code: String, val message: String)

data class AudioTimelinePlan(
    val projectId: String,
    val clips: List<AudioTimelineClip>,
    val issues: List<AudioTimelineIssue>,
) {
    val isValid: Boolean get() = issues.isEmpty()
}

/** Validates audio clip timing and maps scene-local positions to the global project timeline. */
class AudioTimelineEngine {
    fun compile(
        project: VideoProjectDraft,
        availableAssets: List<AssetEntity>,
        sceneTimeline: SceneTimelinePlan,
    ): AudioTimelinePlan {
        val issues = mutableListOf<AudioTimelineIssue>()
        val assetsById = availableAssets.associateBy { it.id }
        val sceneStarts = sceneTimeline.scenes.associateBy { it.sceneIndex }
        val clips = mutableListOf<AudioTimelineClip>()

        project.scenes.forEach { scene ->
            val segment = sceneStarts[scene.index]
            scene.audioClips.forEach clipLoop@{ clip ->
                val asset = assetsById[clip.assetId]
                val prefix = "Adegan ${scene.index}, audio ${clip.id}"
                if (asset == null) {
                    issues += AudioTimelineIssue("MISSING_AUDIO_ASSET", "$prefix: aset tidak ditemukan.")
                    return@clipLoop
                }
                if (!asset.type.equals("AUDIO", ignoreCase = true)) {
                    issues += AudioTimelineIssue("INVALID_AUDIO_ASSET_TYPE", "$prefix: aset bukan audio.")
                    return@clipLoop
                }
                if (segment == null) {
                    issues += AudioTimelineIssue("MISSING_SCENE_TIMELINE", "$prefix: adegan tidak ada di timeline.")
                    return@clipLoop
                }
                val sourceDuration = clip.sourceEndMillis - clip.sourceStartMillis
                if (clip.timelineStartMillis < 0L || clip.sourceStartMillis < 0L ||
                    clip.sourceEndMillis <= clip.sourceStartMillis
                ) {
                    issues += AudioTimelineIssue("INVALID_AUDIO_RANGE", "$prefix: rentang waktu audio tidak valid.")
                    return@clipLoop
                }
                if (clip.timelineStartMillis + sourceDuration > segment.durationMillis) {
                    issues += AudioTimelineIssue("AUDIO_EXCEEDS_SCENE", "$prefix: klip audio melewati batas adegan.")
                    return@clipLoop
                }
                if (!clip.volume.isFinite() || clip.volume !in 0f..1f) {
                    issues += AudioTimelineIssue("INVALID_AUDIO_VOLUME", "$prefix: volume harus 0 sampai 1.")
                    return@clipLoop
                }
                if (clip.fadeInMillis < 0L || clip.fadeOutMillis < 0L ||
                    clip.fadeInMillis + clip.fadeOutMillis > sourceDuration
                ) {
                    issues += AudioTimelineIssue("INVALID_AUDIO_FADE", "$prefix: total fade-in dan fade-out tidak boleh melebihi durasi klip.")
                    return@clipLoop
                }
                clips += AudioTimelineClip(
                    id = clip.id,
                    sceneIndex = scene.index,
                    assetId = clip.assetId,
                    label = asset.name,
                    timelineStartMillis = segment.startMillis + clip.timelineStartMillis,
                    timelineEndMillis = segment.startMillis + clip.timelineStartMillis + sourceDuration,
                    sourceStartMillis = clip.sourceStartMillis,
                    sourceEndMillis = clip.sourceEndMillis,
                    volume = clip.volume,
                    muted = clip.muted,
                    fadeInMillis = clip.fadeInMillis,
                    fadeOutMillis = clip.fadeOutMillis,
                )
            }
        }
        return AudioTimelinePlan(project.id, clips, issues.distinct())
    }
}
