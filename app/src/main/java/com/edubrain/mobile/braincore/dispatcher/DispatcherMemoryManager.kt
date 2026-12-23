package com.edubrain.mobile.braincore.dispatcher

import com.edubrain.mobile.database.DispatcherMemoryDao
import com.edubrain.mobile.database.DispatcherMemoryEntity
import com.edubrain.mobile.database.DispatcherMemoryType
import java.util.UUID

class DispatcherMemoryManager(
    private val dao: DispatcherMemoryDao,
) {
    suspend fun remember(
        type: DispatcherMemoryType,
        content: String,
        projectId: String? = null,
    ) {
        require(content.isNotBlank()) { "Memori tidak boleh kosong." }
        dao.upsert(
            DispatcherMemoryEntity(
                id = UUID.randomUUID().toString(),
                type = type.name,
                content = content.trim(),
                projectId = projectId,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun retrieve(query: String, projectId: String? = null, limit: Int = 6): List<DispatcherMemoryEntity> {
        require(limit > 0) { "Batas memori harus lebih besar dari nol." }
        val recent = dao.getRecent(limit = limit * 3)
        val project = projectId?.let { dao.getForProject(it, limit) }.orEmpty()
        val keywords = query.lowercase()
            .split(Regex("""[^\p{L}\p{N}]+"""))
            .filter { it.length >= 4 }
            .toSet()
        return (project + recent)
            .distinctBy { it.id }
            .map { memory ->
                val words = memory.content.lowercase()
                    .split(Regex("""[^\p{L}\p{N}]+"""))
                    .toSet()
                memory to keywords.intersect(words).size
            }
            .sortedWith(compareByDescending<Pair<DispatcherMemoryEntity, Int>> { it.second }
                .thenByDescending { it.first.createdAt })
            .take(limit)
            .map { it.first }
    }
}
