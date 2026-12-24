package com.edubrain.mobile.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.edubrain.mobile.braincore.dispatcher.DispatcherContainer
import com.edubrain.mobile.database.AppDatabase
import com.edubrain.mobile.database.VideoProjectEntity
import com.edubrain.mobile.video.VideoProjectCodec
import com.edubrain.mobile.video.VideoProjectDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class VideoStudioViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDatabase.get(app).videoProjectDao()
    private val brain = DispatcherContainer.get(app)
    val projects: StateFlow<List<VideoProjectEntity>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _aiTreatment = MutableStateFlow("")
    val aiTreatment: StateFlow<String> = _aiTreatment.asStateFlow()
    private val _aiBusy = MutableStateFlow(false)
    val aiBusy: StateFlow<Boolean> = _aiBusy.asStateFlow()
    private var aiJob: Job? = null

    fun generateAiTreatment(draft: VideoProjectDraft) {
        if (_aiBusy.value) return
        aiJob = viewModelScope.launch {
            _aiBusy.value = true
            _aiTreatment.value = ""
            _message.value = "Memeriksa model AI lokal..."
            try {
                val model = brain.router.availableModels().firstOrNull()
                    ?: throw IllegalStateException("Belum ada model GGUF valid. Impor model melalui menu Create terlebih dahulu.")
                val prompt = buildString {
                    appendLine("Anda adalah sutradara dan penulis storyboard video profesional.")
                    appendLine("Jawab sepenuhnya dalam Bahasa Indonesia.")
                    appendLine("Kembangkan storyboard berikut menjadi arahan produksi yang lebih rinci.")
                    appendLine("Jaga konsistensi karakter, pakaian, lokasi, properti, warna, dan kesinambungan antaradegan.")
                    appendLine("Jangan mengklaim membuat file video. Berikan catatan produksi terstruktur dan praktis.")
                    appendLine("Judul: ${draft.title}")
                    appendLine("Gaya visual: ${draft.visualStyle}")
                    appendLine("Rasio: ${draft.aspectRatio}; durasi: ${draft.targetDurationSeconds} detik.")
                    draft.scenes.forEach { scene ->
                        appendLine("Adegan ${scene.index} (${scene.durationSeconds} detik): ${scene.title}")
                        appendLine("Narasi: ${scene.narration}")
                        appendLine("Visual awal: ${scene.visualDirection}")
                        appendLine("Kamera awal: ${scene.cameraDirection}")
                    }
                }
                _message.value = "AI lokal sedang mengembangkan arahan produksi..."
                val result = brain.router.generate(
                    prompt = prompt,
                    timeoutMillis = AI_TIMEOUT_MILLIS,
                    preferredModel = model,
                ) { token ->
                    _aiTreatment.value = _aiTreatment.value + token
                }
                if (result.isBlank()) throw IllegalStateException("Model tidak menghasilkan arahan produksi.")
                _aiTreatment.value = result.trim()
                _message.value = "Arahan produksi AI selesai. Simpan proyek untuk menyimpan hasilnya."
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
        super.onCleared()
    }

    private companion object {
        const val AI_TIMEOUT_MILLIS = 180_000L
    }
}
