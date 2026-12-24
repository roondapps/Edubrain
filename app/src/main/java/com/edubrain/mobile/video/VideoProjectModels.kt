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

data class VideoSceneDraft(
    val index: Int,
    val title: String,
    val narration: String,
    val visualDirection: String,
    val cameraDirection: String,
    val durationSeconds: Int,
    val requiredAssets: Set<String>,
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
    val renderStatus: VideoRenderStatus = VideoRenderStatus.STORYBOARD_READY,
) {
    val totalSceneDurationSeconds: Int
        get() = scenes.sumOf { it.durationSeconds }
}
