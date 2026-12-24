package com.edubrain.mobile.video

import java.util.UUID

/**
 * Creates a deterministic offline storyboard draft from a text brief.
 *
 * This is the first-stage planner, not a generative video model: it structures
 * supplied narration into scenes and describes the assets a later renderer needs.
 * A local language model can enrich each scene in a subsequent integration.
 */
class VideoPromptPlanner(
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
    private val maximumScenes: Int = 12,
) {
    init {
        require(maximumScenes in 1..30)
    }

    fun createDraft(
        prompt: String,
        requestedDurationSeconds: Int? = null,
        aspectRatio: String = "16:9",
    ): VideoProjectDraft {
        val cleanPrompt = prompt.trim()
        require(cleanPrompt.isNotEmpty()) { "Perintah video tidak boleh kosong." }
        require(aspectRatio in setOf("16:9", "9:16", "1:1")) {
            "Rasio video harus 16:9, 9:16, atau 1:1."
        }

        val duration = (requestedDurationSeconds ?: detectDuration(cleanPrompt) ?: 60)
            .coerceIn(15, 600)
        val style = detectStyle(cleanPrompt)
        val sentences = splitNarration(cleanPrompt).take(maximumScenes)
        val sceneDurations = distributeDuration(duration, sentences.size)
        val title = sentences.first().take(72).let {
            if (it.length < sentences.first().length) "$it…" else it
        }

        val scenes = sentences.mapIndexed { index, narration ->
            val sceneNumber = index + 1
            val assets = when (style) {
                VideoVisualStyle.THREE_D_ANIMATION -> setOf("character", "environment", "lighting")
                VideoVisualStyle.TWO_D_ANIMATION -> setOf("character", "background", "illustration")
                VideoVisualStyle.CINEMATIC -> setOf("environment", "cinematic_visual")
                VideoVisualStyle.SLIDESHOW -> setOf("background", "illustration", "text_overlay")
            }
            VideoSceneDraft(
                index = sceneNumber,
                title = sceneTitle(sceneNumber, sentences.size),
                narration = narration,
                visualDirection = visualDirection(style, narration),
                cameraDirection = cameraDirection(style, sceneNumber),
                durationSeconds = sceneDurations[index],
                requiredAssets = assets,
            )
        }

        return VideoProjectDraft(
            id = idFactory(),
            title = title,
            sourcePrompt = cleanPrompt,
            language = if (containsIndonesianWords(cleanPrompt)) "id" else "id",
            visualStyle = style,
            aspectRatio = aspectRatio,
            targetDurationSeconds = duration,
            scenes = scenes,
        )
    }

    private fun splitNarration(prompt: String): List<String> =
        prompt.replace(Regex("""\s+"""), " ")
            .split(Regex("""(?<=[.!?])\s+|\s*;\s*"""))
            .map(String::trim)
            .filter(String::isNotBlank)
            .ifEmpty { listOf(prompt) }

    private fun detectDuration(prompt: String): Int? {
        val match = Regex("""(?i)(\d+)\s*(menit|minute|minutes|detik|second|seconds)""")
            .find(prompt) ?: return null
        val value = match.groupValues[1].toIntOrNull() ?: return null
        return if (match.groupValues[2].lowercase() in setOf("menit", "minute", "minutes")) {
            value * 60
        } else {
            value
        }
    }

    private fun detectStyle(prompt: String): VideoVisualStyle {
        val value = prompt.lowercase()
        return when {
            listOf("3d", "animasi 3d", "anime 3d").any(value::contains) ->
                VideoVisualStyle.THREE_D_ANIMATION
            listOf("2d", "animasi 2d").any(value::contains) ->
                VideoVisualStyle.TWO_D_ANIMATION
            listOf("cinematic", "sinematik", "film realistis").any(value::contains) ->
                VideoVisualStyle.CINEMATIC
            listOf("slideshow", "presentasi", "slide").any(value::contains) ->
                VideoVisualStyle.SLIDESHOW
            else -> VideoVisualStyle.THREE_D_ANIMATION
        }
    }

    private fun distributeDuration(total: Int, count: Int): List<Int> {
        val base = total / count
        val remainder = total % count
        return List(count) { index -> base + if (index < remainder) 1 else 0 }
    }

    private fun sceneTitle(index: Int, total: Int): String = when {
        total == 1 -> "Adegan utama"
        index == 1 -> "Pembuka"
        index == total -> "Penutup"
        else -> "Adegan $index"
    }

    private fun visualDirection(style: VideoVisualStyle, narration: String): String {
        val styleText = when (style) {
            VideoVisualStyle.THREE_D_ANIMATION -> "Animasi 3D dengan karakter dan lingkungan yang konsisten"
            VideoVisualStyle.TWO_D_ANIMATION -> "Ilustrasi animasi 2D dengan komposisi yang konsisten"
            VideoVisualStyle.CINEMATIC -> "Visual sinematik dengan pencahayaan dan komposisi realistis"
            VideoVisualStyle.SLIDESHOW -> "Slide visual dengan ilustrasi dan teks ringkas"
        }
        return "$styleText yang menggambarkan: $narration"
    }

    private fun cameraDirection(style: VideoVisualStyle, index: Int): String =
        when {
            style == VideoVisualStyle.SLIDESHOW -> "Transisi slide lembut"
            index == 1 -> "Establishing shot, kamera perlahan mendekat"
            index % 2 == 0 -> "Medium shot, gerakan kamera halus"
            else -> "Wide shot, pan perlahan mengikuti fokus adegan"
        }

    private fun containsIndonesianWords(prompt: String): Boolean =
        prompt.lowercase().split(Regex("""\W+""")).any {
            it in setOf("buat", "video", "dengan", "untuk", "dan", "yang", "bahasa", "menit")
        }
}
