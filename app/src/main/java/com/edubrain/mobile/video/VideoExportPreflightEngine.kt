package com.edubrain.mobile.video

import com.edubrain.mobile.database.AssetEntity

enum class ExportIssueSeverity { ERROR, WARNING }

data class ExportPreflightIssue(
    val code: String,
    val severity: ExportIssueSeverity,
    val message: String,
)

data class VideoExportSettings(
    val aspectRatio: String = "16:9",
    val height: Int = 720,
    val framesPerSecond: Int = 30,
) {
    val width: Int
        get() = when (aspectRatio) {
            "9:16" -> height * 9 / 16
            "1:1" -> height
            else -> height * 16 / 9
        }
}

data class VideoExportPreflight(
    val projectId: String,
    val durationMillis: Long,
    val settings: VideoExportSettings,
    val issues: List<ExportPreflightIssue>,
) {
    val isStructurallyValid: Boolean
        get() = issues.none { it.severity == ExportIssueSeverity.ERROR }
    val errors: List<ExportPreflightIssue>
        get() = issues.filter { it.severity == ExportIssueSeverity.ERROR }
    val warnings: List<ExportPreflightIssue>
        get() = issues.filter { it.severity == ExportIssueSeverity.WARNING }
}

/** Validates project inputs before an exporter starts. It does not create an MP4 file. */
class VideoExportPreflightEngine {
    fun compile(
        project: VideoProjectDraft,
        assets: List<AssetEntity>,
        timeline: SceneTimelinePlan,
        animation: SceneAnimationPlan,
        audio: AudioTimelinePlan,
        settings: VideoExportSettings = VideoExportSettings(aspectRatio = project.aspectRatio),
    ): VideoExportPreflight {
        val issues = mutableListOf<ExportPreflightIssue>()
        fun error(code: String, message: String) {
            issues += ExportPreflightIssue(code, ExportIssueSeverity.ERROR, message)
        }
        fun warning(code: String, message: String) {
            issues += ExportPreflightIssue(code, ExportIssueSeverity.WARNING, message)
        }

        if (timeline.projectId != project.id || animation.projectId != project.id || audio.projectId != project.id) {
            error("PROJECT_ID_MISMATCH", "Data timeline, animasi, atau audio bukan milik proyek yang sama.")
        }
        timeline.issues.forEach { error(it.code, it.message) }
        animation.issues.forEach { error(it.code, it.message) }
        audio.issues.forEach { error(it.code, it.message) }

        if (project.scenes.isEmpty() || timeline.durationMillis <= 0L) {
            error("EMPTY_PROJECT", "Proyek harus memiliki minimal satu adegan dengan durasi valid.")
        }
        if (settings.aspectRatio !in setOf("16:9", "9:16", "1:1")) {
            error("INVALID_ASPECT_RATIO", "Rasio video harus 16:9, 9:16, atau 1:1.")
        }
        if (settings.height !in setOf(480, 720, 1080)) {
            error("UNSUPPORTED_RESOLUTION", "Resolusi tinggi harus 480p, 720p, atau 1080p.")
        }
        if (settings.framesPerSecond !in setOf(24, 30, 60)) {
            error("UNSUPPORTED_FRAME_RATE", "Frame rate yang didukung adalah 24, 30, atau 60 FPS.")
        }

        val assetsById = assets.associateBy { it.id }
        project.scenes.forEach { scene ->
            val sceneAssets = scene.assetIds.mapNotNull(assetsById::get)
            val visualAssets = sceneAssets.filter {
                it.type.equals("IMAGE", true) || it.type.equals("MODEL", true)
            }
            if (visualAssets.isEmpty()) {
                warning("SCENE_WITHOUT_VISUAL_ASSET", "Adegan \${scene.index} belum memiliki aset visual terpasang.")
            }
            sceneAssets.filter { it.type.equals("MODEL", true) }
                .filterNot { it.filePath.endsWith(".glb", ignoreCase = true) }
                .forEach {
                    warning("MODEL_FORMAT_NOT_PREVIEWABLE", "Model \${it.name} bukan file GLB; pratinjau 3D saat ini memerlukan GLB.")
                }
            sceneAssets.filter { it.type.equals("VIDEO", true) }.forEach {
                warning("VIDEO_ASSET_RENDER_SUPPORT_PENDING", "Aset video \${it.name} belum didukung oleh pipeline render proyek.")
            }
        }

        return VideoExportPreflight(
            projectId = project.id,
            durationMillis = timeline.durationMillis,
            settings = settings,
            issues = issues.distinct(),
        )
    }
}
