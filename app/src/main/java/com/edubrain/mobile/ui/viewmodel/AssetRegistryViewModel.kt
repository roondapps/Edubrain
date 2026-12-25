package com.edubrain.mobile.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.edubrain.mobile.database.AppDatabase
import com.edubrain.mobile.database.AssetEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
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

    fun importMedia(uri: Uri) {
        viewModelScope.launch {
            var copiedFile: File? = null
            try {
                val app = getApplication<Application>()
                val imported = withContext(Dispatchers.IO) {
                    val resolver = app.contentResolver
                    val mimeType = resolver.getType(uri).orEmpty().lowercase()
                    val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }?.takeIf { it.isNotBlank() } ?: "media-${UUID.randomUUID()}"
                    val extension = displayName.substringAfterLast('.', "").takeIf { it.matches(Regex("[A-Za-z0-9]{1,10}")) }
                    val type = when {
                        mimeType.startsWith("image/") -> "IMAGE"
                        mimeType.startsWith("audio/") -> "AUDIO"
                        mimeType.startsWith("video/") -> "VIDEO"
                        extension.equals("glb", ignoreCase = true) || mimeType == "model/gltf-binary" -> "MODEL"
                        else -> "OTHER"
                    }
                    val folder = File(app.filesDir, "assets").apply { if (!exists() && !mkdirs()) error("Tidak dapat membuat folder aset.") }
                    val id = UUID.randomUUID().toString()
                    val target = File(folder, id + (extension?.let { ".$it" } ?: ""))
                    val temp = File(folder, "$id.tmp")
                    try {
                        val input = resolver.openInputStream(uri) ?: error("File tidak dapat dibuka.")
                        input.use { source ->
                            FileOutputStream(temp).use { output ->
                                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                var total = 0L
                                while (true) {
                                    val count = source.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    require(total <= MAX_IMPORT_BYTES) { "Ukuran file melebihi batas 250 MB." }
                                    output.write(buffer, 0, count)
                                }
                                output.fd.sync()
                            }
                        }
                        check(temp.renameTo(target)) { "Gagal menyimpan salinan file." }
                    } catch (error: Exception) {
                        temp.delete()
                        throw error
                    }
                    val now = System.currentTimeMillis()
                    Triple(
                        AssetEntity(
                            id = id,
                            name = displayName,
                            type = type,
                            filePath = target.absolutePath,
                            characterId = null,
                            tags = "",
                            notes = "Diimpor dari penyimpanan perangkat.",
                            createdAt = now,
                            updatedAt = now,
                        ),
                        target,
                        mimeType,
                    )
                }
                copiedFile = imported.second
                dao.upsert(imported.first)
                _message.value = "File berhasil diimpor ke penyimpanan lokal (${imported.first.type})."
            } catch (error: CancellationException) {
                copiedFile?.delete()
                throw error
            } catch (error: Exception) {
                copiedFile?.delete()
                _message.value = "Gagal mengimpor file: ${error.message ?: "kesalahan tidak diketahui"}"
            }
        }
    }

    fun deleteAsset(id: String) {
        viewModelScope.launch {
            try {
                val asset = assets.value.firstOrNull { it.id == id }
                dao.deleteById(id)
                asset?.filePath?.takeIf { it.isNotBlank() }?.let { path ->
                    withContext(Dispatchers.IO) {
                        val file = File(path)
                        val assetRoot = File(getApplication<Application>().filesDir, "assets").canonicalFile
                        if (file.canonicalPath.startsWith(assetRoot.path + File.separator)) file.delete()
                    }
                }
                _message.value = "Aset dan file lokalnya dihapus dari katalog."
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

    private companion object {
        const val MAX_IMPORT_BYTES = 250L * 1024L * 1024L
    }
}
