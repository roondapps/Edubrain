package com.edubrain.mobile.ai

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LocalModel(
    val fileName: String,
    val file: File,
    val sizeBytes: Long,
    val isIntact: Boolean,
)

class ModelManager(private val modelsDirectory: File) {
    suspend fun importGguf(contentResolver: ContentResolver, uri: Uri): LocalModel =
        withContext(Dispatchers.IO) {
            val sourceName = contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
            } ?: "model.gguf"
            val safeName = sourceName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
            if (!safeName.lowercase(Locale.ROOT).endsWith(".gguf")) {
                throw IOException("Pilih file model dengan ekstensi .gguf.")
            }
            if (safeName.dropLast(".gguf".length).isBlank()) {
                throw IOException("Nama file model tidak valid.")
            }
            if (!modelsDirectory.exists() && !modelsDirectory.mkdirs()) {
                throw IOException("Folder model tidak dapat dibuat.")
            }

            val target = uniqueTarget(safeName)
            val temporary = File(modelsDirectory, "${target.name}.importing")
            try {
                val input = contentResolver.openInputStream(uri)
                    ?: throw IOException("File model tidak dapat dibuka.")
                input.use { source ->
                    temporary.outputStream().buffered().use { output -> source.copyTo(output) }
                }
                if (!ModelIntegrityChecker.hasGgufHeader(temporary)) {
                    throw IOException("File yang dipilih bukan GGUF yang valid.")
                }
                val digest = ModelIntegrityChecker.sha256(temporary)
                if (!temporary.renameTo(target)) throw IOException("File model tidak dapat disimpan.")
                File(modelsDirectory, "${target.name}.sha256").writeText(digest)
                LocalModel(target.name, target, target.length(), isIntact = true)
            } catch (error: Exception) {
                temporary.delete()
                target.delete()
                File(modelsDirectory, "${target.name}.sha256").delete()
                throw error
            }
        }

    suspend fun listModels(): List<LocalModel> = withContext(Dispatchers.IO) {
        modelsDirectory.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".gguf", ignoreCase = true) }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
            .map { LocalModel(it.name, it, it.length(), ModelIntegrityChecker.isIntact(it)) }
    }

    suspend fun delete(model: LocalModel) = withContext(Dispatchers.IO) {
        if (model.file.parentFile?.canonicalFile != modelsDirectory.canonicalFile) {
            throw IOException("Lokasi model tidak valid.")
        }
        if (!model.file.delete()) throw IOException("Model tidak dapat dihapus.")
        File(modelsDirectory, "${model.fileName}.sha256").delete()
    }

    private fun uniqueTarget(fileName: String): File {
        val base = fileName.dropLast(".gguf".length)
        var index = 0
        while (true) {
            val suffix = if (index == 0) "" else "_$index"
            val target = File(modelsDirectory, "$base$suffix.gguf")
            if (!target.exists() && !File(modelsDirectory, "${target.name}.sha256").exists()) return target
            index++
        }
    }
}
