package com.edubrain.mobile.video

import android.view.Surface
import com.google.android.filament.Colors
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.Filament
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * First real Filament-to-MediaCodec surface renderer.
 *
 * This adapter intentionally renders one GLB asset per export session. It is
 * the foundation for connecting the existing GLB preview to MP4 export;
 * multi-asset scene composition and project keyframe evaluation remain a
 * subsequent integration step.
 *
 * All Filament calls must be made from the same thread that first calls render.
 * The Surface is owned by MediaCodec and is never released by this class.
 */
class FilamentGlbExportRenderer(
    private val modelFile: File,
    private val width: Int,
    private val height: Int,
    private val animationClipIndex: Int = 0,
) : VideoExportSurfaceRenderer, Closeable {
    private var ownerThreadId: Long? = null
    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: com.google.android.filament.Scene? = null
    private var view: com.google.android.filament.View? = null
    private var camera: com.google.android.filament.Camera? = null
    private var swapChain: com.google.android.filament.SwapChain? = null
    private var assetLoader: AssetLoader? = null
    private var materialProvider: MaterialProvider? = null
    private var resourceLoader: ResourceLoader? = null
    private var asset: FilamentAsset? = null
    private var lightEntity: Int = 0
    private var closed = false
    private var lastPresentationTimeUs = -1L
    private var presentationOriginNanos: Long? = null

    init {
        require(width >= 16 && width % 2 == 0) { "Lebar render harus genap dan minimal 16 piksel." }
        require(height >= 16 && height % 2 == 0) { "Tinggi render harus genap dan minimal 16 piksel." }
        require(animationClipIndex >= 0) { "Indeks animasi tidak boleh negatif." }
    }

    override fun render(frame: VideoExportFrame, outputSurface: Surface) {
        check(!closed) { "Renderer Filament sudah ditutup." }
        checkThreadOrClaim()
        require(outputSurface.isValid) { "Surface input encoder tidak valid." }
        require(frame.presentationTimeUs > lastPresentationTimeUs) {
            "Timestamp frame harus meningkat secara monoton."
        }

        if (engine == null) initialize(outputSurface)
        val activeRenderer = checkNotNull(renderer)
        val activeSwapChain = checkNotNull(swapChain)
        val activeView = checkNotNull(view)
        val activeAsset = checkNotNull(asset)

        activeAsset.instance.animator?.let { animator ->
            if (animationClipIndex < animator.animationCount) {
                val duration = animator.getAnimationDuration(animationClipIndex)
                if (duration > 0f) {
                    val timeSeconds = frame.projectTimeMillis / 1_000f
                    animator.applyAnimation(animationClipIndex, timeSeconds % duration)
                    animator.updateBoneMatrices()
                }
            }
        }

        val originNanos = presentationOriginNanos ?: System.nanoTime().also {
            presentationOriginNanos = it
        }
        val targetPresentationNanos = originNanos +
            frame.presentationTimeUs * NANOS_PER_MICROSECOND
        activeRenderer.setPresentationTime(targetPresentationNanos)
        check(activeRenderer.beginFrame(activeSwapChain, System.nanoTime())) {
            "Filament menolak frame ${frame.index}; ekspor dihentikan agar frame tidak hilang."
        }
        try {
            activeRenderer.render(activeView)
        } finally {
            activeRenderer.endFrame()
        }
        lastPresentationTimeUs = frame.presentationTimeUs
    }

    override fun close() {
        if (closed) return
        if (ownerThreadId != null) checkThreadOrClaim()
        closed = true
        releaseResources()
    }

    private fun initialize(outputSurface: Surface) {
        if (!modelFile.isFile) throw IOException("File GLB tidak ditemukan: ${modelFile.absolutePath}")
        if (!modelFile.extension.equals("glb", ignoreCase = true)) {
            throw IOException("Renderer ekspor saat ini hanya menerima file .glb.")
        }
        if (modelFile.length() !in 1..MAX_MODEL_BYTES) {
            throw IOException("Ukuran GLB harus antara 1 byte dan 100 MB.")
        }

        try {
            if (!filamentInitialized) {
                synchronized(FilamentGlbExportRenderer::class.java) {
                    if (!filamentInitialized) {
                        Filament.init()
                        filamentInitialized = true
                    }
                }
            }

            val createdEngine = Engine.create()
            engine = createdEngine
            renderer = createdEngine.createRenderer()
            val createdScene = createdEngine.createScene()
            scene = createdScene
            val cameraEntity = EntityManager.get().create()
            val createdCamera = createdEngine.createCamera(cameraEntity)
            camera = createdCamera
            createdCamera.setExposure(16.0f, 1.0f / 125.0f, 100.0f)
            createdCamera.setLensProjection(
                28.0f,
                width.toFloat() / height.toFloat(),
                0.05f,
                1_000.0f,
            )
            createdCamera.lookAt(0.0f, 0.0f, 4.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f)

            val createdView = createdEngine.createView()
            view = createdView
            createdView.scene = createdScene
            createdView.camera = createdCamera
            createdView.viewport = Viewport(0, 0, width, height)
            swapChain = createdEngine.createSwapChain(outputSurface)

            val (red, green, blue) = Colors.cct(6_500.0f)
            val light = EntityManager.get().create()
            lightEntity = light
            LightManager.Builder(LightManager.Type.SUN)
                .color(red, green, blue)
                .intensity(100_000.0f)
                .direction(0.0f, -1.0f, 0.0f)
                .castShadows(true)
                .build(createdEngine, light)
            createdScene.addEntity(light)

            val provider = UbershaderProvider(createdEngine)
            materialProvider = provider
            val loader = AssetLoader(createdEngine, provider, EntityManager.get())
            assetLoader = loader
            val resources = ResourceLoader(createdEngine, true)
            resourceLoader = resources

            val bytes = modelFile.readBytes()
            val buffer = ByteBuffer.allocateDirect(bytes.size)
                .order(ByteOrder.nativeOrder())
                .put(bytes)
                .apply { flip() }
            val loadedAsset = loader.createAsset(buffer)
                ?: throw IOException("Filament tidak dapat membaca file GLB.")
            asset = loadedAsset
            resources.loadResources(loadedAsset)
            loadedAsset.releaseSourceData()
            createdScene.addEntities(loadedAsset.entities)
            createdScene.addEntities(loadedAsset.lightEntities)
            normalizeAssetRoot(createdEngine, loadedAsset)
        } catch (error: Exception) {
            releaseResources()
            throw error
        }
    }

    private fun normalizeAssetRoot(targetEngine: Engine, targetAsset: FilamentAsset) {
        val bounds = targetAsset.boundingBox
        val center = bounds.center
        val halfExtent = bounds.halfExtent
        val maxExtent = max(halfExtent[0], max(halfExtent[1], halfExtent[2])) * 2f
        require(maxExtent > 0f && maxExtent.isFinite()) { "Bounding box GLB tidak valid." }
        val scale = 2f / maxExtent
        val matrix = floatArrayOf(
            scale, 0f, 0f, 0f,
            0f, scale, 0f, 0f,
            0f, 0f, scale, 0f,
            -center[0] * scale, -center[1] * scale, -center[2] * scale - 4f, 1f,
        )
        val transforms = targetEngine.transformManager
        if (transforms.hasComponent(targetAsset.root)) {
            transforms.setTransform(transforms.getInstance(targetAsset.root), matrix)
        }
    }

    private fun releaseResources() {
        val targetEngine = engine ?: return
        runCatching { targetEngine.flushAndWait() }
        runCatching {
            asset?.let { loaded ->
                scene?.removeEntities(loaded.entities)
                scene?.removeEntities(loaded.lightEntities)
                assetLoader?.destroyAsset(loaded)
            }
        }
        asset = null
        runCatching { resourceLoader?.destroy() }
        resourceLoader = null
        runCatching { assetLoader?.destroy() }
        assetLoader = null
        runCatching { materialProvider?.destroyMaterials() }
        runCatching { materialProvider?.destroy() }
        materialProvider = null
        runCatching { swapChain?.let { targetEngine.destroySwapChain(it) } }
        swapChain = null
        runCatching { renderer?.let { targetEngine.destroyRenderer(it) } }
        renderer = null
        runCatching { view?.let { targetEngine.destroyView(it) } }
        view = null
        runCatching { scene?.let { targetEngine.destroyScene(it) } }
        scene = null
        camera?.let { activeCamera ->
            val entity = activeCamera.entity
            runCatching { targetEngine.destroyCameraComponent(entity) }
            runCatching { EntityManager.get().destroy(entity) }
        }
        camera = null
        if (lightEntity != 0) {
            runCatching { targetEngine.destroyEntity(lightEntity) }
            runCatching { EntityManager.get().destroy(lightEntity) }
            lightEntity = 0
        }
        runCatching { targetEngine.destroy() }
        engine = null
    }

    private fun checkThreadOrClaim() {
        val current = Thread.currentThread().id
        val owner = ownerThreadId
        if (owner == null) ownerThreadId = current
        else check(owner == current) {
            "Seluruh operasi renderer Filament harus berjalan pada thread yang sama."
        }
    }

    private companion object {
        const val MAX_MODEL_BYTES = 100L * 1024L * 1024L
        const val NANOS_PER_MICROSECOND = 1_000L
        @Volatile var filamentInitialized = false
    }
}
