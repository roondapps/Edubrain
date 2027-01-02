package com.edubrain.mobile.video

import java.io.File

/**
 * Executes the currently supported real MP4 export path: one scene backed by
 * one local GLB, rendered with the GLB's first native animation clip (if any).
 *
 * This deliberately rejects multi-scene and multi-asset projects rather than
 * silently rendering the same model for every scene or ignoring scene cuts.
 * Audio mixing, image/video composition, and project keyframe binding are not
 * part of this constrained exporter yet.
 */
class SingleGlbMp4Exporter {
    fun export(
        timeline: SceneTimelinePlan,
        settings: VideoExportSettings,
        modelFile: File,
        outputFile: File,
        isCancelled: () -> Boolean = { false },
        onProgress: (VideoExportProgress) -> Unit = {},
    ): VideoExportResult {
        require(timeline.isValid) { "Timeline tidak valid; perbaiki kesalahan timeline sebelum ekspor." }
        require(timeline.scenes.size == 1) {
            "Ekspor GLB langsung saat ini hanya mendukung satu adegan. Ekspor multi-adegan belum diaktifkan."
        }
        require(modelFile.isFile && modelFile.extension.equals("glb", ignoreCase = true)) {
            "Pilih satu aset model GLB lokal yang valid untuk adegan ini."
        }
        require(settings.aspectRatio in setOf("16:9", "9:16", "1:1")) {
            "Rasio ekspor tidak didukung."
        }
        require(settings.height in setOf(480, 720, 1080)) {
            "Resolusi ekspor harus 480p, 720p, atau 1080p."
        }

        val schedule = VideoExportFrameSchedule.create(
            timeline = timeline,
            framesPerSecond = settings.framesPerSecond,
            maxFrames = MAX_EXPORT_FRAMES,
        )
        val width = settings.width / 2 * 2
        val height = settings.height / 2 * 2
        val renderer = FilamentGlbExportRenderer(
            modelFile = modelFile,
            width = width,
            height = height,
        )
        val encoder = Mp4SurfaceEncoder(
            outputFile = outputFile,
            config = Mp4VideoConfig.fromExportSettings(settings),
        )
        val sink = Mp4SurfaceEncoderFrameSink(encoder, renderer)
        try {
            return VideoExportPipeline().export(
                timeline = timeline,
                schedule = schedule,
                sink = sink,
                isCancelled = isCancelled,
                onProgress = onProgress,
            )
        } finally {
            renderer.close()
        }
    }

    private companion object {
        // Bound the first mobile export path to roughly 2 minutes at 30 FPS.
        const val MAX_EXPORT_FRAMES = 3_600L
    }
}
