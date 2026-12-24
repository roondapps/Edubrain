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
            renderStatus = VideoRenderStatus.valueOf(root.getString("renderStatus")),
        )
    }
}
