package com.edubrain.mobile.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.edubrain.mobile.database.AppDatabase
import com.edubrain.mobile.database.AssetEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class AssetRegistryViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDatabase.get(app).assetDao()

    val assets: StateFlow<List<AssetEntity>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun saveAsset(
        id: String?,
        name: String,
        type: String,
        filePath: String,
        characterId: String,
        tags: String,
        notes: String,
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            _message.value = "Nama aset wajib diisi."
            return
        }
        val cleanType = type.trim().uppercase().ifBlank { "OTHER" }
        viewModelScope.launch {
            try {
                val existing = id?.let { key -> assets.value.firstOrNull { it.id == key } }
                val now = System.currentTimeMillis()
                dao.upsert(
                    AssetEntity(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        name = cleanName,
                        type = cleanType,
                        filePath = filePath.trim(),
                        characterId = characterId.trim().ifBlank { null },
                        tags = tags.trim(),
                        notes = notes.trim(),
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                    ),
                )
                _message.value = "Metadata aset berhasil disimpan."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _message.value = "Gagal menyimpan aset: ${error.message ?: "kesalahan tidak diketahui"}"
            }
        }
    }

    fun deleteAsset(id: String) {
        viewModelScope.launch {
            try {
                dao.deleteById(id)
                _message.value = "Aset dihapus dari katalog."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _message.value = "Gagal menghapus aset: ${error.message ?: "kesalahan tidak diketahui"}"
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
