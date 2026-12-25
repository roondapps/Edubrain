package com.edubrain.mobile.video

import org.json.JSONArray
import org.json.JSONObject

/** Stable JSON codec for storing storyboard drafts in the local Room database. */
object VideoProjectCodec {
    fun encode(project: VideoProjectDraft): String = JSONObject().apply {
        put("id", project.id)
        put("title", project.title)
        put("sourcePrompt", project.sourcePrompt)
        put("language", project.language)
        put("visualStyle", project.visualStyle.name)
        put("aspectRatio", project.aspectRatio)
        put("targetDurationSeconds", project.targetDurationSeconds)
        put("renderStatus", project.renderStatus.name)
        put("aiTreatment", project.aiTreatment)
        put("assetIds", JSONArray(project.assetIds))
        put("characters", JSONArray().apply {
            project.characters.forEach { character ->
                put(JSONObject().apply {
                    put("id", character.id)
                    put("name", character.name)
                    put("role", character.role)
                    put("appearance", character.appearance)
                    put("outfit", character.outfit)
                    put("colorPalette", character.colorPalette)
                    put("voiceDescription", character.voiceDescription)
                    put("personality", character.personality)
                    put("continuityRules", character.continuityRules)
                })
            }
        })
        put("scenes", JSONArray().apply {
            project.scenes.forEach { scene ->
                put(JSONObject().apply {
                    put("index", scene.index)
                    put("title", scene.title)
                    put("narration", scene.narration)
                    put("visualDirection", scene.visualDirection)
                    put("cameraDirection", scene.cameraDirection)
                    put("durationSeconds", scene.durationSeconds)
                    put("requiredAssets", JSONArray(scene.requiredAssets.toList()))
                    put("assetIds", JSONArray(scene.assetIds.toList()))
                    put("audioClips", JSONArray().apply {
                        scene.audioClips.forEach { clip ->
                            put(JSONObject().apply {
                                put("id", clip.id)
                                put("assetId", clip.assetId)
                                put("timelineStartMillis", clip.timelineStartMillis)
                                put("sourceStartMillis", clip.sourceStartMillis)
                                put("sourceEndMillis", clip.sourceEndMillis)
                                put("volume", clip.volume.toDouble())
                                put("muted", clip.muted)
                                put("fadeInMillis", clip.fadeInMillis)
                                put("fadeOutMillis", clip.fadeOutMillis)
                            })
                        }
                    })
                    put("animationTracks", JSONArray().apply {
                        scene.animationTracks.forEach { track ->
                            put(JSONObject().apply {
                                put("id", track.id)
                                put("targetId", track.targetId)
                                put("targetName", track.targetName)
                                put("property", track.property.name)
                                put("keyframes", JSONArray().apply {
                                    track.keyframes.forEach { keyframe ->
                                        put(JSONObject().apply {
                                            put("timeMillis", keyframe.timeMillis)
                                            put("value", keyframe.value)
                                            put("interpolation", keyframe.interpolation.name)
                                        })
                                    }
                                })
                            })
                        }
                    })
                })
            }
        })
    }.toString()

    fun decode(json: String): VideoProjectDraft {
        val root = JSONObject(json)
        val scenesJson = root.getJSONArray("scenes")
        val scenes = (0 until scenesJson.length()).map { index ->
            val scene = scenesJson.getJSONObject(index)
            val assets = scene.getJSONArray("requiredAssets")
            VideoSceneDraft(
                index = scene.getInt("index"),
                title = scene.getString("title"),
                narration = scene.getString("narration"),
                visualDirection = scene.getString("visualDirection"),
                cameraDirection = scene.getString("cameraDirection"),
                durationSeconds = scene.getInt("durationSeconds"),
                requiredAssets = (0 until assets.length()).map { assets.getString(it) }.toSet(),
                assetIds = scene.optJSONArray("assetIds")?.let { values ->
                    (0 until values.length()).map { values.getString(it) }.toSet()
                } ?: emptySet(),
                audioClips = scene.optJSONArray("audioClips")?.let { clips ->
                    (0 until clips.length()).map { clipIndex ->
                        val clip = clips.getJSONObject(clipIndex)
                        AudioClipDraft(
                            id = clip.getString("id"),
                            assetId = clip.getString("assetId"),
                            timelineStartMillis = clip.optLong("timelineStartMillis", 0L),
                            sourceStartMillis = clip.optLong("sourceStartMillis", 0L),
                            sourceEndMillis = clip.getLong("sourceEndMillis"),
                            volume = clip.optDouble("volume", 1.0).toFloat(),
                            muted = clip.optBoolean("muted", false),
                            fadeInMillis = clip.optLong("fadeInMillis", 0L),
                            fadeOutMillis = clip.optLong("fadeOutMillis", 0L),
                        )
                    }
                } ?: emptyList(),
                animationTracks = scene.optJSONArray("animationTracks")?.let { tracks ->
                    (0 until tracks.length()).map { trackIndex ->
                        val track = tracks.getJSONObject(trackIndex)
                        val keyframes = track.optJSONArray("keyframes") ?: JSONArray()
                        SceneAnimationTrack(
                            id = track.getString("id"),
                            targetId = track.getString("targetId"),
                            targetName = track.optString("targetName", ""),
                            property = AnimationProperty.valueOf(track.getString("property")),
                            keyframes = (0 until keyframes.length()).map { keyframeIndex ->
                                val keyframe = keyframes.getJSONObject(keyframeIndex)
                                AnimationKeyframe(
                                    timeMillis = keyframe.getLong("timeMillis"),
                                    value = keyframe.getDouble("value"),
                                    interpolation = KeyframeInterpolation.valueOf(
                                        keyframe.optString("interpolation", "LINEAR"),
                                    ),
                                )
                            },
                        )
                    }
                } ?: emptyList(),
            )
        }
        return VideoProjectDraft(
            id = root.getString("id"),
            title = root.getString("title"),
            sourcePrompt = root.getString("sourcePrompt"),
            language = root.getString("language"),
            visualStyle = VideoVisualStyle.valueOf(root.getString("visualStyle")),
            aspectRatio = root.getString("aspectRatio"),
            targetDurationSeconds = root.getInt("targetDurationSeconds"),
            scenes = scenes,
            aiTreatment = root.optString("aiTreatment", ""),
            characters = root.optJSONArray("characters")?.let { characters ->
                (0 until characters.length()).map { index ->
                    val character = characters.getJSONObject(index)
                    CharacterBible(
                        id = character.getString("id"),
                        name = character.getString("name"),
                        role = character.optString("role", "Karakter utama"),
                        appearance = character.optString("appearance", ""),
                        outfit = character.optString("outfit", ""),
                        colorPalette = character.optString("colorPalette", ""),
                        voiceDescription = character.optString("voiceDescription", ""),
                        personality = character.optString("personality", ""),
                        continuityRules = character.optString(
                            "continuityRules",
                            "Pertahankan wajah, proporsi tubuh, rambut, pakaian, dan warna pada semua adegan.",
                        ),
                    )
                }
            } ?: emptyList(),
            renderStatus = VideoRenderStatus.valueOf(root.getString("renderStatus")),
            assetIds = root.optJSONArray("assetIds")?.let { values ->
                (0 until values.length()).map { values.getString(it) }
            } ?: emptyList(),
        )
    }
}
