package com.edubrain.mobile.ui.components

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.Filament
import com.google.android.filament.utils.ModelViewer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Offline GLB preview backed by Filament.
 *
 * The model file must already be copied into app-private storage. GLB bytes are read off the
 * UI thread; Filament receives a direct buffer on the main thread.
 */
@Composable
fun FilamentGlbPreview(
    filePath: String,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { context -> FilamentGlbSurfaceView(context).apply { setModelPath(filePath) } },
        update = { view -> view.setModelPath(filePath) },
        modifier = modifier,
    )
}

private class FilamentGlbSurfaceView(context: Context) : SurfaceView(context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var modelViewer: ModelViewer? = null
    private var modelPath: String? = null
    private var loadedPath: String? = null
    private var loadRequest = 0
    private var loader: ExecutorService? = null

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            modelViewer?.render(frameTimeNanos)
            if (isAttachedToWindow) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun setModelPath(path: String) {
        if (modelPath == path) return
        modelPath = path
        loadedPath = null
        loadRequest++
        loadModelIfReady()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!filamentInitialized) {
            synchronized(FilamentGlbSurfaceView::class.java) {
                if (!filamentInitialized) {
                    Filament.init()
                    filamentInitialized = true
                }
            }
        }
        loader = Executors.newSingleThreadExecutor { task ->
            Thread(task, "edubrain-glb-loader").apply { isDaemon = true }
        }
        modelViewer = ModelViewer(this).also { viewer ->
            setOnTouchListener(viewer)
        }
        Choreographer.getInstance().postFrameCallback(frameCallback)
        loadModelIfReady()
    }

    override fun onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        loadRequest++
        loader?.shutdownNow()
        loader = null
        // ModelViewer registers its own detach listener and releases its Filament resources
        // when this SurfaceView detaches. Its API does not expose a destroy() method.
        modelViewer = null
        loadedPath = null
        super.onDetachedFromWindow()
    }

    private fun loadModelIfReady() {
        val path = modelPath ?: return
        val executor = loader ?: return
        val viewer = modelViewer ?: return
        if (loadedPath == path) return

        val request = ++loadRequest
        loadedPath = path
        executor.execute {
            try {
                val file = File(path)
                require(file.isFile) { "File model tidak ditemukan." }
                require(file.extension.equals("glb", ignoreCase = true)) {
                    "Format pratinjau saat ini hanya mendukung .glb."
                }
                require(file.length() in 1..MAX_PREVIEW_BYTES) {
                    "Ukuran model untuk pratinjau maksimal 100 MB."
                }
                val bytes = file.readBytes()
                val buffer = ByteBuffer.allocateDirect(bytes.size)
                    .order(ByteOrder.nativeOrder())
                    .put(bytes)
                    .apply { flip() }

                mainHandler.post {
                    if (request != loadRequest || !isAttachedToWindow || modelViewer !== viewer) return@post
                    runCatching {
                        viewer.loadModelGlb(buffer)
                        viewer.transformToUnitCube()
                    }.onFailure {
                        loadedPath = null
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    if (request == loadRequest) loadedPath = null
                }
            }
        }
    }

    private companion object {
        const val MAX_PREVIEW_BYTES = 100L * 1024L * 1024L
        @Volatile var filamentInitialized = false
    }
}
