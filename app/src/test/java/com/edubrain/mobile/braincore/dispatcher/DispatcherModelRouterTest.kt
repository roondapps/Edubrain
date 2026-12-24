package com.edubrain.mobile.braincore.dispatcher

import com.edubrain.mobile.ai.LocalInferenceEngine
import com.edubrain.mobile.ai.LocalModel
import com.edubrain.mobile.ai.ModelIntegrityChecker
import com.edubrain.mobile.ai.ModelManager
import com.edubrain.mobile.storage.DeviceSnapshot
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DispatcherModelRouterTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test fun choosesOnlyIntactModelAndStreamsItsFinalTokens() = runBlocking {
        val directory = temporaryFolder.newFolder("models")
        val modelFile = createModel(directory, "valid.gguf")
        createModel(directory, "broken.gguf").also {
            File(directory, "${it.name}.sha256").writeText("incorrect")
        }
        val engine = FakeInferenceEngine()
        val router = router(directory, engine)
        val chunks = mutableListOf<String>()
        val answer = router.generate("prompt", 1_000) { chunks += it }
        assertEquals("final answer", answer)
        assertEquals(listOf("final ", "answer"), chunks)
        assertEquals(modelFile.absolutePath, engine.loadedModelPath)
        assertEquals(1, engine.loadCalls)
    }

    @Test fun timeoutStopsInferenceAndReportsFailure() = runBlocking {
        val directory = temporaryFolder.newFolder("timeout-models")
        createModel(directory, "valid.gguf")
        val engine = FakeInferenceEngine(blockGenerate = true)
        val router = router(directory, engine)
        try {
            router.generate("prompt", 20) { }
            throw AssertionError("Expected timeout.")
        } catch (_: TaskTimeoutException) {
            assertEquals(1, engine.cancelCalls)
        }
    }

    @Test fun timeoutAlsoStopsModelLoadingBeforeGenerationStarts() = runBlocking {
        val directory = temporaryFolder.newFolder("slow-load-models")
        createModel(directory, "valid.gguf")
        val engine = FakeInferenceEngine(blockLoad = true)
        val router = router(directory, engine)
        try {
            router.generate("prompt", 20) { }
            throw AssertionError("Expected model-load timeout.")
        } catch (error: TaskTimeoutException) {
            assertTrue(error.message.orEmpty().contains("Pemuatan model"))
            assertEquals(1, engine.loadCalls)
            assertEquals(0, engine.generateCalls)
            assertEquals(1, engine.cancelCalls)
        }
    }

    @Test fun coroutineCancellationCancelsNativeGeneration() = runBlocking {
        val directory = temporaryFolder.newFolder("cancel-models")
        createModel(directory, "valid.gguf")
        val engine = FakeInferenceEngine(blockGenerate = true)
        val router = router(directory, engine)
        val job = launch {
            router.generate("prompt", 10_000) { }
        }
        withTimeout(1_000) {
            while (engine.generateCalls == 0) delay(5)
        }
        job.cancel()
        job.join()
        assertTrue(engine.cancelCalls > 0)
    }

    private fun router(directory: File, engine: FakeInferenceEngine) = DispatcherModelRouter(
        modelManager = ModelManager(directory),
        inferenceEngine = engine,
        resources = DispatcherResourceManager {
            DeviceSnapshot(
                "test",
                33,
                listOf("arm64-v8a"),
                8L * 1024 * MIB,
                8L * 1024 * MIB,
                false,
                1L,
                1L,
            )
        },
    )

    private fun createModel(directory: File, name: String): File {
        val file = File(directory, name)
        file.writeBytes("GGUFdata".toByteArray())
        File(directory, "$name.sha256").writeText(ModelIntegrityChecker.sha256(file))
        return file
    }

    private class FakeInferenceEngine(
        private val blockLoad: Boolean = false,
        private val blockGenerate: Boolean = false,
    ) : LocalInferenceEngine {
        override var loadedModelPath: String? = null
            private set
        var loadCalls = 0
        var cancelCalls = 0
        var generateCalls = 0

        override suspend fun load(model: LocalModel) {
            loadCalls++
            if (blockLoad) delay(30_000)
            loadedModelPath = model.file.absolutePath
        }

        override suspend fun generate(prompt: String, onToken: (String) -> Unit) {
            generateCalls++
            if (blockGenerate) {
                try {
                    delay(30_000)
                } catch (error: CancellationException) {
                    throw error
                }
            } else {
                onToken("final ")
                onToken("answer")
            }
        }

        override fun cancel() {
            cancelCalls++
        }

        override suspend fun unload() {
            loadedModelPath = null
        }
    }

    private companion object {
        const val MIB = 1024L * 1024L
    }
}
