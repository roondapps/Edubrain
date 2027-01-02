package com.edubrain.mobile.ui.viewmodel

import android.app.Application
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.edubrain.mobile.ai.LocalModel
import com.edubrain.mobile.braincore.dispatcher.DispatcherContainer
import com.edubrain.mobile.database.AppDatabase
import com.edubrain.mobile.database.AssetEntity
import com.edubrain.mobile.database.VideoProjectEntity
import com.edubrain.mobile.video.VideoProjectCodec
import com.edubrain.mobile.video.VideoProjectDraft
import com.edubrain.mobile.video.SceneTimelineEngine
import com.edubrain.mobile.video.VideoExportSettings
import com.edubrain.mobile.video.SingleGlbMp4Exporter
import com.edubrain.mobile.video.VideoExportProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

class VideoStudioViewModel(app: Application) : AndroidViewModel(app) {
    private val database = AppDatabase.get(app)
    private val dao = database.videoProjectDao()
    val assets: StateFlow<List<AssetEntity>> = database.assetDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val brain = DispatcherContainer.get(app)
    val projects: StateFlow<List<VideoProjectEntity>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _aiTreatment = MutableStateFlow("")
    val aiTreatment: StateFlow<String> = _aiTreatment.asStateFlow()
    private val _aiBusy = MutableStateFlow(false)
    val aiBusy: StateFlow<Boolean> = _aiBusy.asStateFlow()
    private val _models = MutableStateFlow<List<LocalModel>>(emptyList())
    val models: StateFlow<List<LocalModel>> = _models.asStateFlow()
    private val _selectedModelName = MutableStateFlow<String?>(null)
    val selectedModelName: StateFlow<String?> = _selectedModelName.asStateFlow()
    private var aiJob: Job? = null
    private var exportJob: Job? = null
    private val _exportBusy = MutableStateFlow(false)
    val exportBusy: StateFlow<Boolean> = _exportBusy.asStateFlow()
    private val _exportProgress = MutableStateFlow<VideoExportProgress?>(null)
    val exportProgress: StateFlow<VideoExportProgress?> = _exportProgress.asStateFlow()

    init {
        refreshModels()
    }

    fun refreshModels() {
        viewModelScope.launch {
            try {
                val available = brain.modelManager.listModels()
                _models.value = available
                val current = _selectedModelName.value
                _selectedModelName.value = available.firstOrNull {
                    it.fileName == current && it.isIntact
                }?.fileName ?: available.firstOrNull { it.isIntact }?.fileName
                if (available.none { it.isIntact }) {
                    _message.value = "Belum ada model GGUF valid. Impor model melalui menu Create."
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _message.value = "Gagal membaca model lokal: ${error.message ?: "kesalahan tidak diketahui"}"
            }
        }
    }

    fun selectModel(fileName: String) {
        val model = _models.value.firstOrNull { it.fileName == fileName && it.isIntact }
        if (model != null && !_aiBusy.value) {
            _selectedModelName.value = model.fileName
            _message.value = "Model Video Studio dipilih: ${model.fileName}"
        }
    }

    fun generateAiTreatment(draft: VideoProjectDraft) {
        if (_aiBusy.value) return
        val model = _models.value.firstOrNull {
            it.fileName == _selectedModelName.value && it.isIntact
        }
        if (model == null) {
            _message.value = "Pilih model GGUF yang valid terlebih dahulu."
            refreshModels()
            return
        }
        aiJob = viewModelScope.launch {
            _aiBusy.value = true
            _aiTreatment.value = ""
            _message.value = "Menyiapkan model ${model.fileName}..."
            try {
                val prompt = buildString {
                    appendLine("Anda adalah sutradara dan penulis storyboard video profesional.")
                    appendLine("Jawab sepenuhnya dalam Bahasa Indonesia.")
                    appendLine("Kembangkan storyboard berikut menjadi arahan produksi yang lebih rinci.")
                    appendLine("Jaga konsistensi karakter, pakaian, lokasi, properti, warna, dan kesinambungan antaradegan.")
                    appendLine("Jangan mengklaim membuat file video. Berikan catatan produksi terstruktur dan praktis.")
                    appendLine("Judul: ${draft.title}")
                    appendLine("Gaya visual: ${draft.visualStyle}")
                    appendLine("Rasio: ${draft.aspectRatio}; durasi: ${draft.targetDurationSeconds} detik.")
                    val selectedAssets = assets.value.filter { it.id in draft.assetIds }
                    if (selectedAssets.isNotEmpty()) {
                        appendLine("ASET PROYEK YANG DIPILIH — gunakan sebagai referensi produksi dan jangan mengganti identitasnya:")
                        selectedAssets.forEach { asset ->
                            appendLine("Aset: ${asset.name}; jenis: ${asset.type}; file lokal: ${asset.filePath}; terkait Character ID: ${asset.characterId.orEmpty()}; tag: ${asset.tags}; catatan: ${asset.notes}")
                        }
                    }
                    if (draft.characters.isNotEmpty()) {
                        appendLine("CHARACTER BIBLE — identitas berikut wajib konsisten di semua adegan:")
                        draft.characters.forEach { character ->
                            appendLine("Karakter: ${character.name}; peran: ${character.role}.")
                            appendLine("Ciri fisik/wajah: ${character.appearance}")
                            appendLine("Pakaian/aksesori: ${character.outfit}")
                            appendLine("Palet warna: ${character.colorPalette}")
                            appendLine("Suara: ${character.voiceDescription}")
                            appendLine("Kepribadian: ${character.personality}")
                            appendLine("Aturan kontinuitas: ${character.continuityRules}")
                        }
                    }
                    draft.scenes.forEach { scene ->
                        appendLine("Adegan ${scene.index} (${scene.durationSeconds} detik): ${scene.title}")
                        appendLine("Narasi: ${scene.narration}")
                        appendLine("Visual awal: ${scene.visualDirection}")
                        appendLine("Kamera awal: ${scene.cameraDirection}")
                        val sceneAssets = assets.value.filter { it.id in scene.assetIds }
                        if (sceneAssets.isNotEmpty()) {
                            appendLine("Aset khusus adegan ini: ${sceneAssets.joinToString { "${it.name} (${it.type})" }}")
                        }
                    }
                }
                _message.value = "AI lokal (${model.fileName}) sedang mengembangkan arahan produksi..."
                val result = brain.router.generate(
                    prompt = prompt,
                    timeoutMillis = AI_TIMEOUT_MILLIS,
                    preferredModel = model,
                ) { token ->
                    _aiTreatment.value = _aiTreatment.value + token
                }
                if (result.isBlank()) throw IllegalStateException("Model tidak menghasilkan arahan produksi.")
                _aiTreatment.value = result.trim()
                _message.value = "Arahan produksi selesai dengan ${model.fileName}. Simpan proyek untuk menyimpan hasilnya."
            } catch (error: CancellationException) {
                brain.router.cancel()
                _message.value = "Pembuatan arahan AI dibatalkan."
                throw error
            } catch (error: Exception) {
                _message.value = "AI lokal gagal: ${error.message ?: "kesalahan tidak diketahui"}"
            } finally {
                _aiBusy.value = false
            }
        }
    }

    fun cancelAiTreatment() {
        brain.router.cancel()
        aiJob?.cancel()
        aiJob = null
    }

    fun saveDraft(draft: VideoProjectDraft) {
        viewModelScope.launch {
            try {
                val existing = projects.value.firstOrNull { it.id == draft.id }
                val now = System.currentTimeMillis()
                val treatment = _aiTreatment.value.trim().ifBlank { draft.aiTreatment }
                val toSave = draft.copy(aiTreatment = treatment)
                dao.upsert(
                    VideoProjectEntity(
                        id = toSave.id,
                        title = toSave.title,
                        draftJson = VideoProjectCodec.encode(toSave),
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                    ),
                )
                _message.value = "Proyek berhasil disimpan di ponsel."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _message.value = "Gagal menyimpan proyek: ${error.message ?: "kesalahan tidak diketahui"}"
            }
        }
    }

    fun exportSingleGlb(project: VideoProjectDraft) {
        if (_exportBusy.value) return
        val scene = project.scenes.singleOrNull()
        if (scene == null) {
            _message.value = "Ekspor MP4 saat ini hanya mendukung proyek satu adegan."
            return
        }
        val sceneAssets = assets.value.filter { it.id in scene.assetIds }
        val glbAssets = sceneAssets.filter {
            it.type.equals("MODEL", ignoreCase = true) &&
                it.filePath.endsWith(".glb", ignoreCase = true)
        }
        if (glbAssets.size != 1) {
            _message.value = "Pilih tepat satu aset model GLB pada adegan ini sebelum ekspor."
            return
        }
        val modelFile = File(glbAssets.single().filePath)
        if (!modelFile.isFile) {
            _message.value = "File GLB tidak ditemukan di penyimpanan perangkat."
            return
        }

        exportJob = viewModelScope.launch {
            _exportBusy.value = true
            _exportProgress.value = null
            val worker = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
            val temporaryOutput = File(getApplication<Application>().cacheDir, "edubrain-export-${project.id}.mp4")
            try {
                _message.value = "Menyiapkan render MP4..."
                val result = withContext(worker) {
                    val timeline = SceneTimelineEngine().compile(project, assets.value)
                    val settings = VideoExportSettings(
                        aspectRatio = project.aspectRatio,
                        height = 720,
                        framesPerSecond = 30,
                    )
                    val exportResult = SingleGlbMp4Exporter().export(
                        timeline = timeline,
                        settings = settings,
                        modelFile = modelFile,
                        outputFile = temporaryOutput,
                        isCancelled = { Thread.currentThread().isInterrupted },
                        onProgress = { progress -> _exportProgress.value = progress },
                    )
                    check(temporaryOutput.isFile && temporaryOutput.length() > 0L) {
                        "Encoder tidak menghasilkan file MP4."
                    }
                    val resolver = getApplication<Application>().contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, "Edubrain-${project.title.replace(Regex("[^A-Za-z0-9_-]"), "_")}.mp4")
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Edubrain")
                            put(MediaStore.Video.Media.IS_PENDING, 1)
                        }
                    }
                    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("Tidak dapat membuat tujuan video di galeri.")
                    try {
                        resolver.openOutputStream(uri, "w")?.use { output ->
                            FileInputStream(temporaryOutput).use { input -> input.copyTo(output) }
                        } ?: error("Tidak dapat menulis file MP4 ke galeri.")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            resolver.update(uri, ContentValues().apply {
                                put(MediaStore.Video.Media.IS_PENDING, 0)
                            }, null, null)
                        }
                        uri to exportResult
                    } catch (error: Exception) {
                        resolver.delete(uri, null, null)
                        throw error
                    }
                }
                val (savedUri, exportResult) = result
                _message.value = "Video MP4 berhasil disimpan ke Galeri: Movies/Edubrain. Durasi ${exportResult.durationMillis / 1000L} detik, ${exportResult.framesWritten} frame."
            } catch (error: CancellationException) {
                _message.value = "Ekspor MP4 dibatalkan."
                throw error
            } catch (error: Exception) {
                _message.value = "Ekspor MP4 gagal: ${error.message ?: "kesalahan tidak diketahui"}"
            } finally {
                temporaryOutput.delete()
                worker.close()
                _exportBusy.value = false
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
    }

    fun loadTreatment(value: String) {
        _aiTreatment.value = value
    }

    fun deleteProject(id: String) {
        viewModelScope.launch {
            try {
                dao.deleteById(id)
                _message.value = "Proyek dihapus."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _message.value = "Gagal menghapus proyek: ${error.message ?: "kesalahan tidak diketahui"}"
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    override fun onCleared() {
        cancelAiTreatment()
        cancelExport()
        super.onCleared()
    }

    private companion object {
        const val AI_TIMEOUT_MILLIS = 180_000L
    }
}
