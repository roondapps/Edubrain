package com.edubrain.mobile.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test

class VideoProjectCodecTest {
    @Test
    fun roundTripsProjectAndSceneMetadata() {
        val original = VideoPromptPlanner(idFactory = { "stable-id" }).createDraft(
            "Buat video edukasi bisnis 3D. Jelaskan modal usaha.",
            requestedDurationSeconds = 75,
            aspectRatio = "9:16",
        )

        val enriched = original.copy(
            aiTreatment = "Karakter utama memakai jaket biru; lokasi tetap konsisten.",
            assetIds = listOf("asset-image-1", "asset-audio-2"),
            scenes = original.scenes.mapIndexed { index, scene ->
                if (index == 0) scene.copy(
                    assetIds = setOf("asset-scene-1"),
                    audioClips = listOf(
                        AudioClipDraft(
                            id = "audio-clip-1",
                            assetId = "asset-audio-2",
                            timelineStartMillis = 1_500L,
                            sourceStartMillis = 500L,
                            sourceEndMillis = 4_000L,
                            volume = 0.65f,
                            muted = false,
                            fadeInMillis = 750L,
                            fadeOutMillis = 1_250L,
                        ),
                    ),
                    animationTracks = listOf(
                        SceneAnimationTrack(
                            id = "camera-x",
                            targetId = "camera",
                            targetName = "Kamera",
                            property = AnimationProperty.POSITION_X,
                            keyframes = listOf(
                                AnimationKeyframe(0L, 0.0),
                                AnimationKeyframe(1_000L, 12.5, KeyframeInterpolation.EASE_IN_OUT),
                            ),
                        ),
                    ),
                ) else scene
            },
            characters = listOf(
                CharacterBible(
                    id = "char-1",
                    name = "Bima",
                    role = "Tokoh utama",
                    appearance = "Rambut hitam pendek, mata cokelat, tinggi sedang",
                    outfit = "Jaket biru dan celana krem",
                    colorPalette = "Biru, krem, cokelat",
                    voiceDescription = "Suara pria muda, hangat dan jelas",
                    personality = "Ramah, ingin tahu, tekun",
                ),
            ),
        )
        val decoded = VideoProjectCodec.decode(VideoProjectCodec.encode(enriched))

        assertEquals(enriched, decoded)
        assertEquals(original.totalSceneDurationSeconds, decoded.totalSceneDurationSeconds)
        assertTrue(decoded.scenes.first().requiredAssets.contains("character"))
        assertEquals(listOf("asset-image-1", "asset-audio-2"), decoded.assetIds)
        assertEquals(setOf("asset-scene-1"), decoded.scenes.first().assetIds)
        assertEquals(enriched.scenes.first().animationTracks, decoded.scenes.first().animationTracks)
        assertEquals(enriched.scenes.first().audioClips, decoded.scenes.first().audioClips)
    }

    @Test
    fun decodesOlderDraftWithoutCharacterBible() {
        val original = VideoPromptPlanner(idFactory = { "legacy-id" }).createDraft("Video edukasi sederhana.")
        val legacyJson = JSONObject(VideoProjectCodec.encode(original)).apply {
            remove("characters")
        }.toString()

        val decoded = VideoProjectCodec.decode(legacyJson)

        assertTrue(decoded.characters.isEmpty())
        assertTrue(decoded.assetIds.isEmpty())
        assertTrue(decoded.scenes.all { it.assetIds.isEmpty() })
        assertTrue(decoded.scenes.all { it.animationTracks.isEmpty() })
        assertTrue(decoded.scenes.all { it.audioClips.isEmpty() })
        assertEquals(original.sourcePrompt, decoded.sourcePrompt)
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
