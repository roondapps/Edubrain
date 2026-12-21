package com.edubrain.mobile.ai

interface LocalInferenceEngine {
    val loadedModelPath: String?

    suspend fun load(model: LocalModel)
    suspend fun generate(prompt: String, onToken: (String) -> Unit)
    fun cancel()
    suspend fun unload()
}
