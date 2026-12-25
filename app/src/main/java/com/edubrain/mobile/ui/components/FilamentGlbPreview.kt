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
import com.edubrain.mobile.video.AnimatedTargetState

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Metadata for one animation clip embedded in an imported GLB model. */
data class GlbAnimationClipInfo(
    val index: Int,
    val name: String,
    val durationSeconds: Float,
)

/**
 * Offline GLB preview backed by Filament.
 *
 * The model file must already be copied into app-private storage. GLB bytes are read off the
 * UI thread; Filament receives a direct buffer on the main thread.
 */
@Composable
fun FilamentGlbPreview(
    filePath: String,
    animatedState: AnimatedTargetState? = null,
    animationClipIndex: Int = 0,
    animationTimeSeconds: Float = 0f,
    playGlbAnimation: Boolean = false,
    onAnimationClipsChanged: (List<GlbAnimationClipInfo>) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { context -> FilamentGlbSurfaceView(context).apply {
            setModelPath(filePath)
            setAnimatedState(animatedState)
            setGlbAnimation(animationClipIndex, animationTimeSeconds, playGlbAnimation)
            setAnimationClipsCallback(onAnimationClipsChanged)
        } },
        update = { view ->
            view.setModelPath(filePath)
            view.setAnimatedState(animatedState)
            view.setGlbAnimation(animationClipIndex, animationTimeSeconds, playGlbAnimation)
            view.setAnimationClipsCallback(onAnimationClipsChanged)
        },
        modifier = modifier,
    )
}

private class FilamentGlbSurfaceView(context: Context) : SurfaceView(context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var modelViewer: ModelViewer? = null
    private var modelPath: String? = null
    private var loadedPath: String? = null
    private var animatedState: AnimatedTargetState? = null
    private var animationClipIndex: Int = 0
    private var animationTimeSeconds: Float = 0f
    private var playGlbAnimation: Boolean = false
    private var onAnimationClipsChanged: (List<GlbAnimationClipInfo>) -> Unit = {}
    private var baseRootTransform: FloatArray? = null
    private var loadRequest = 0
    private var loader: ExecutorService? = null

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            modelViewer?.let { viewer ->
                applyGlbAnimation(viewer)
                applyAnimatedTransform(viewer, animatedState)
                viewer.render(frameTimeNanos)
            }
            if (isAttachedToWindow) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun setAnimatedState(state: AnimatedTargetState?) {
        animatedState = state
    }

    fun setAnimationClipsCallback(callback: (List<GlbAnimationClipInfo>) -> Unit) {
        onAnimationClipsChanged = callback
    }

    fun setGlbAnimation(index: Int, timeSeconds: Float, enabled: Boolean) {
        animationClipIndex = index.coerceAtLeast(0)
        animationTimeSeconds = timeSeconds.coerceAtLeast(0f)
        playGlbAnimation = enabled
    }

    fun setModelPath(path: String) {
        if (modelPath == path) return
        modelPath = path
        loadedPath = null
        baseRootTransform = null
        onAnimationClipsChanged(emptyList())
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
            // ModelViewer 1.56 does not autoplay animations; this view applies
            // the selected clip explicitly from the scene timeline in doFrame().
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
        baseRootTransform = null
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
                        val animator = viewer.animator
                        val clips = if (animator == null) emptyList() else {
                            (0 until animator.animationCount).map { index ->
                                val rawName = animator.getAnimationName(index).trim()
                                GlbAnimationClipInfo(
                                    index = index,
                                    name = rawName.ifBlank { "Klip ${index + 1}" },
                                    durationSeconds = animator.getAnimationDuration(index),
                                )
                            }
                        }
                        onAnimationClipsChanged(clips)
                        viewer.transformToUnitCube()
                        viewer.asset?.let { asset ->
                            val transforms = viewer.engine.transformManager
                            if (transforms.hasComponent(asset.root)) {
                                baseRootTransform = transforms.getTransform(
                                    transforms.getInstance(asset.root),
                                    FloatArray(16),
                                )
                            }
                        }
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

    private fun applyGlbAnimation(viewer: ModelViewer) {
        if (!playGlbAnimation) return
        val animator = viewer.animator ?: return
        if (animationClipIndex !in 0 until animator.animationCount) return
        val clipDuration = animator.getAnimationDuration(animationClipIndex)
        if (clipDuration <= 0f) return
        val clipTime = animationTimeSeconds % clipDuration
        animator.applyAnimation(animationClipIndex, clipTime)
        animator.updateBoneMatrices()
    }

    private fun applyAnimatedTransform(viewer: ModelViewer, state: AnimatedTargetState?) {
        val asset = viewer.asset ?: return
        val transforms = viewer.engine.transformManager
        if (!transforms.hasComponent(asset.root)) return
        val instance = transforms.getInstance(asset.root)
        val base = baseRootTransform ?: return
        val animation = state ?: return
        val radiansX = animation.rotationX * PI / 180.0
        val radiansY = animation.rotationY * PI / 180.0
        val radiansZ = animation.rotationZ * PI / 180.0
        val sx = animation.scaleX.toFloat().coerceIn(0.01f, 100f)
        val sy = animation.scaleY.toFloat().coerceIn(0.01f, 100f)
        val sz = animation.scaleZ.toFloat().coerceIn(0.01f, 100f)
        val cx = cos(radiansX).toFloat()
        val sxr = sin(radiansX).toFloat()
        val cy = cos(radiansY).toFloat()
        val syr = sin(radiansY).toFloat()
        val cz = cos(radiansZ).toFloat()
        val szr = sin(radiansZ).toFloat()

        // Column-major matrix: T * Rz * Ry * Rx * S.
        val scale = floatArrayOf(
            sx, 0f, 0f, 0f,
            0f, sy, 0f, 0f,
            0f, 0f, sz, 0f,
            0f, 0f, 0f, 1f,
        )
        val rx = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, cx, sxr, 0f,
            0f, -sxr, cx, 0f,
            0f, 0f, 0f, 1f,
        )
        val ry = floatArrayOf(
            cy, 0f, -syr, 0f,
            0f, 1f, 0f, 0f,
            syr, 0f, cy, 0f,
            0f, 0f, 0f, 1f,
        )
        val rz = floatArrayOf(
            cz, szr, 0f, 0f,
            -szr, cz, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f,
        )
        val translation = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            animation.positionX.toFloat(), animation.positionY.toFloat(),
            animation.positionZ.toFloat(), 1f,
        )
        val animated = multiply4x4(
            multiply4x4(multiply4x4(multiply4x4(translation, rz), ry), rx),
            scale,
        )
        transforms.setTransform(instance, multiply4x4(base, animated))
    }

    private fun multiply4x4(left: FloatArray, right: FloatArray): FloatArray {
        val result = FloatArray(16)
        for (column in 0..3) {
            for (row in 0..3) {
                var value = 0f
                for (index in 0..3) {
                    value += left[index * 4 + row] * right[column * 4 + index]
                }
                result[column * 4 + row] = value
            }
        }
        return result
    }

    private companion object {
        const val MAX_PREVIEW_BYTES = 100L * 1024L * 1024L
        @Volatile var filamentInitialized = false
    }
}
