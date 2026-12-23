package com.edubrain.mobile.braincore.dispatcher

import com.edubrain.mobile.ai.LocalInferenceEngine
import com.edubrain.mobile.ai.LocalModel
import com.edubrain.mobile.ai.ModelManager
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException

class DispatcherModelRouter(
    private val modelManager: ModelManager,
    private val inferenceEngine: LocalInferenceEngine,
    private val resources: DispatcherResourceManager,
) {
    private val inferenceMutex = Mutex()

    val loadedModelPath: String?
        get() = inferenceEngine.loadedModelPath

    suspend fun availableModels(): List<LocalModel> =
        modelManager.listModels().filter { it.isIntact }

    suspend fun generate(
        prompt: String,
        timeoutMillis: Long,
        preferredModel: LocalModel? = null,
        onToken: (String) -> Unit,
    ): String = inferenceMutex.withLock {
        val model = chooseModel(preferredModel)
        if (inferenceEngine.loadedModelPath != model.file.absolutePath) {
            val assessment = resources.assess(model)
            if (!assessment.canLoad) {
                throw InsufficientMemoryException(
                    "RAM tersedia tidak cukup untuk model. " +
                        "Tersedia ${assessment.snapshot.availRamBytes} byte; " +
                        "perkiraan kebutuhan ${assessment.estimatedWorkingSetBytes} byte.",
                )
            }
            inferenceEngine.load(model)
        }
        val output = StringBuilder()
        try {
            withTimeout(timeoutMillis) {
                inferenceEngine.generate(prompt) { token ->
                    output.append(token)
                    onToken(token)
                }
            }
        } catch (error: TimeoutCancellationException) {
            inferenceEngine.cancel()
            throw TaskTimeoutException("Tugas melewati batas waktu ${timeoutMillis}ms.")
        } catch (error: CancellationException) {
            inferenceEngine.cancel()
            throw error
        }
        output.toString()
    }

    fun cancel() {
        inferenceEngine.cancel()
    }

    suspend fun unload() {
        inferenceMutex.withLock { inferenceEngine.unload() }
    }

    suspend fun unloadIfIdle() {
        if (inferenceMutex.tryLock()) {
            try {
                inferenceEngine.unload()
            } finally {
                inferenceMutex.unlock()
            }
        }
    }

    private suspend fun chooseModel(preferredModel: LocalModel?): LocalModel {
        val models = availableModels()
        if (preferredModel != null) {
            return models.firstOrNull { it.file.absolutePath == preferredModel.file.absolutePath }
                ?: throw IOException("Model yang dipilih tidak lagi valid.")
        }
        val loadedPath = inferenceEngine.loadedModelPath
        return models.firstOrNull { it.file.absolutePath == loadedPath }
            ?: models.firstOrNull()
            ?: throw IOException("Tidak ada model GGUF lokal yang valid.")
    }
}

class InsufficientMemoryException(message: String) : IOException(message)
class TaskTimeoutException(message: String) : IOException(message)
