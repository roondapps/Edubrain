package com.edubrain.mobile.video

enum class VideoVisualStyle {
    THREE_D_ANIMATION,
    TWO_D_ANIMATION,
    CINEMATIC,
    SLIDESHOW,
}

enum class VideoRenderStatus {
    DRAFT,
    STORYBOARD_READY,
    RENDERING,
    EXPORTED,
    FAILED,
}

enum class AnimationProperty {
    POSITION_X,
    POSITION_Y,
    POSITION_Z,
    ROTATION_X,
    ROTATION_Y,
    ROTATION_Z,
    SCALE_X,
    SCALE_Y,
    SCALE_Z,
    OPACITY,
}

enum class KeyframeInterpolation {
    LINEAR,
    HOLD,
    EASE_IN_OUT,
}

data class AnimationKeyframe(
    val timeMillis: Long,
    val value: Double,
    val interpolation: KeyframeInterpolation = KeyframeInterpolation.LINEAR,
)

data class SceneAnimationTrack(
    val id: String,
    val targetId: String,
    val targetName: String,
    val property: AnimationProperty,
    val keyframes: List<AnimationKeyframe>,
)

data class AudioClipDraft(
    val id: String,
    val assetId: String,
    val timelineStartMillis: Long = 0L,
    val sourceStartMillis: Long = 0L,
    val sourceEndMillis: Long,
    val volume: Float = 1f,
    val muted: Boolean = false,
    val fadeInMillis: Long = 0L,
    val fadeOutMillis: Long = 0L,
)

data class VideoSceneDraft(
    val index: Int,
    val title: String,
    val narration: String,
    val visualDirection: String,
    val cameraDirection: String,
    val durationSeconds: Int,
    val requiredAssets: Set<String>,
    val assetIds: Set<String> = emptySet(),
    val animationTracks: List<SceneAnimationTrack> = emptyList(),
    val audioClips: List<AudioClipDraft> = emptyList(),
)

/** Stable visual identity reused across every scene in a project. */
data class CharacterBible(
    val id: String,
    val name: String,
    val role: String = "Karakter utama",
    val appearance: String = "",
    val outfit: String = "",
    val colorPalette: String = "",
    val voiceDescription: String = "",
    val personality: String = "",
    val continuityRules: String = "Pertahankan wajah, proporsi tubuh, rambut, pakaian, dan warna pada semua adegan.",
)

data class VideoProjectDraft(
    val id: String,
    val title: String,
    val sourcePrompt: String,
    val language: String,
    val visualStyle: VideoVisualStyle,
    val aspectRatio: String,
    val targetDurationSeconds: Int,
    val scenes: List<VideoSceneDraft>,
    val aiTreatment: String = "",
    val characters: List<CharacterBible> = emptyList(),
    val renderStatus: VideoRenderStatus = VideoRenderStatus.STORYBOARD_READY,
    val assetIds: List<String> = emptyList(),
) {
    val totalSceneDurationSeconds: Int
        get() = scenes.sumOf { it.durationSeconds }
}
