package com.edubrain.mobile.repository

import com.edubrain.mobile.database.ProjectDao
import com.edubrain.mobile.database.ProjectEntity
import kotlinx.coroutines.flow.Flow

class ProjectRepository(
    private val dao: ProjectDao,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    /** Data terbaru lebih dulu. */
    fun observeAll(): Flow<List<ProjectEntity>> = dao.observeAll()

    suspend fun add(title: String, description: String): Long {
        val now = clock()
        return dao.insert(
            ProjectEntity(title = title, description = description, createdAt = now, updatedAt = now),
        )
    }

    suspend fun delete(id: Long) = dao.deleteById(id)
}
