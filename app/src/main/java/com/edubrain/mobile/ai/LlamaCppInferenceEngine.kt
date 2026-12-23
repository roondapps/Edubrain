package com.edubrain.mobile.ai

import android.content.Context
import com.edubrain.mobile.storage.DeviceStatusReader
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class LlamaCppInferenceEngine(context: Context) : LocalInferenceEngine {
    private val appContext = context.applicationContext
    @Volatile
    private var nativeHandle: Long = 0L

    override val loadedModelPath: String?
        get() = if (nativeHandle == 0L) null else loadedPath

    @Volatile
    private var loadedPath: String? = null

    @Volatile
    private var activeParser: Qwen3OutputParser? = null

    override suspend fun load(model: LocalModel) {
        try {
            withContext(Dispatchers.IO) {
                releaseLoadedModel()
                if (!model.isIntact || !ModelIntegrityChecker.isIntact(model.file)) {
                    throw IOException("Integritas model gagal diperiksa.")
                }
                val device = DeviceStatusReader.read(appContext)
                val estimatedWorkingSet = model.sizeBytes + maxOf(768L * MIB, model.sizeBytes / 2)
                if (device.lowMemory || device.availRamBytes < estimatedWorkingSet) {
                    throw IOException("RAM tersedia tidak cukup untuk memuat model ini dengan aman.")
                }
                val handle = LlamaCppNative.loadModel(model.file.absolutePath, 2048)
                if (handle == 0L) throw IOException("llama.cpp gagal memuat model.")
                nativeHandle = handle
                loadedPath = model.file.absolutePath
            }
        } catch (error: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) { releaseLoadedModel() }
            throw error
        }
    }

    override suspend fun generate(prompt: String, onToken: (String) -> Unit) {
        val handle = nativeHandle
        if (handle == 0L) throw IllegalStateException("Muat model sebelum memulai percakapan.")
        val parser = Qwen3OutputParser()
        activeParser = parser
        try {
            withContext(Dispatchers.IO) {
                LlamaCppNative.generate(handle, prompt) { chunk ->
                    parser.accept(chunk).takeIf { it.isNotEmpty() }?.let(onToken)
                }
            }
            when (val result = parser.finish()) {
                is Qwen3OutputResult.FinalAnswer -> Unit
                Qwen3OutputResult.NoFinalAnswer -> throw NoFinalAnswerException()
                Qwen3OutputResult.Cancelled -> throw CancellationException("Generasi dibatalkan.")
            }
        } catch (error: CancellationException) {
            parser.cancel()
            throw error
        } finally {
            if (activeParser === parser) activeParser = null
        }
    }

    override fun cancel() {
        activeParser?.cancel()
        val handle = nativeHandle
        if (handle != 0L) LlamaCppNative.cancel(handle)
    }

    override suspend fun unload() = withContext(Dispatchers.IO) {
        releaseLoadedModel()
    }

    private fun releaseLoadedModel() {
        activeParser?.cancel()
        val handle = nativeHandle
        if (handle != 0L) {
            LlamaCppNative.cancel(handle)
            LlamaCppNative.unloadModel(handle)
            nativeHandle = 0L
            loadedPath = null
        }
    }

    private companion object {
        const val MIB = 1024L * 1024L
    }
}

internal object LlamaCppNative {
    init {
        System.loadLibrary("edubrain_inference")
    }

    external fun loadModel(path: String, contextSize: Int): Long
    external fun generate(handle: Long, prompt: String, callback: TokenCallback)
    external fun cancel(handle: Long)
    external fun unloadModel(handle: Long)
}

fun interface TokenCallback {
    fun onToken(token: String)
}
