package com.edubrain.mobile.braincore.dispatcher

import com.edubrain.mobile.ai.LocalInferenceEngine
import com.edubrain.mobile.ai.LocalModel
import com.edubrain.mobile.ai.ModelManager
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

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
        require(timeoutMillis > 0) { "Batas waktu harus lebih dari nol." }
        try {
            withTimeout(timeoutMillis) {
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
                    // The timeout covers model loading as well as token generation.
                    inferenceEngine.load(model)
                }
                val output = StringBuilder()
                inferenceEngine.generate(prompt) { token ->
                    output.append(token)
                    onToken(token)
                }
                output.toString()
            }
        } catch (error: TimeoutCancellationException) {
            inferenceEngine.cancel()
            throw TaskTimeoutException(
                "Pemuatan model atau pembuatan jawaban melewati batas waktu ${timeoutMillis}ms.",
            )
        } catch (error: CancellationException) {
            inferenceEngine.cancel()
            throw error
        }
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
