package com.edubrain.mobile.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoProjectCodecTest {
    @Test
    fun roundTripsProjectAndSceneMetadata() {
        val original = VideoPromptPlanner(idFactory = { "stable-id" }).createDraft(
            "Buat video edukasi bisnis 3D. Jelaskan modal usaha.",
            requestedDurationSeconds = 75,
            aspectRatio = "9:16",
        )

        val enriched = original.copy(aiTreatment = "Karakter utama memakai jaket biru; lokasi tetap konsisten.")
        val decoded = VideoProjectCodec.decode(VideoProjectCodec.encode(enriched))

        assertEquals(enriched, decoded)
        assertEquals(original.totalSceneDurationSeconds, decoded.totalSceneDurationSeconds)
        assertTrue(decoded.scenes.first().requiredAssets.contains("character"))
    }

    @Test
    fun preservesQuotesAndIndonesianCharactersInPrompt() {
        val prompt = "Buat cerita: \"Usaha kecil\" tumbuh bersama keluarga."
        val original = VideoPromptPlanner(idFactory = { "unicode-id" }).createDraft(prompt)

        val decoded = VideoProjectCodec.decode(VideoProjectCodec.encode(original))

        assertEquals(prompt, decoded.sourcePrompt)
        assertEquals(original.scenes.first().narration, decoded.scenes.first().narration)
    }
}
