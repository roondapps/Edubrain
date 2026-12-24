package com.edubrain.mobile.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.edubrain.mobile.database.AppDatabase
import com.edubrain.mobile.database.VideoProjectEntity
import com.edubrain.mobile.video.VideoProjectCodec
import com.edubrain.mobile.video.VideoProjectDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class VideoStudioViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDatabase.get(app).videoProjectDao()

    val projects: StateFlow<List<VideoProjectEntity>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun saveDraft(draft: VideoProjectDraft) {
        viewModelScope.launch {
            try {
                val existing = projects.value.firstOrNull { it.id == draft.id }
                val now = System.currentTimeMillis()
                dao.upsert(
                    VideoProjectEntity(
                        id = draft.id,
                        title = draft.title,
                        draftJson = VideoProjectCodec.encode(draft),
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
}
