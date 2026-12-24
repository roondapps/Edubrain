package com.edubrain.mobile.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface DispatcherDao {
    @Query("SELECT * FROM dispatcher_tasks WHERE subtaskId IS NULL ORDER BY updatedAt DESC LIMIT :limit")
    fun observeTaskHistory(limit: Int): Flow<List<DispatcherTaskEntity>>

    @Query("SELECT * FROM dispatcher_tasks WHERE taskId = :taskId ORDER BY createdAt ASC")
    fun observeTask(taskId: String): Flow<List<DispatcherTaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: DispatcherTaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tasks: List<DispatcherTaskEntity>)

    @Transaction
    suspend fun upsertTaskWithSubtasks(task: DispatcherTaskEntity, subtasks: List<DispatcherTaskEntity>) {
        upsert(task)
        upsertAll(subtasks)
    }

    @Query(
        "UPDATE dispatcher_tasks SET status = :status, output = :output, modelName = :modelName, " +
            "updatedAt = :updatedAt, error = :error, warnings = :warnings WHERE id = :id",
    )
    suspend fun updateResult(
        id: String,
        status: String,
        output: String?,
        modelName: String?,
        updatedAt: Long,
        error: String?,
        warnings: String,
    )

    @Query("DELETE FROM dispatcher_tasks WHERE taskId = :taskId")
    suspend fun deleteTask(taskId: String)

    @Query(
        "UPDATE dispatcher_tasks SET status = :status, updatedAt = :updatedAt, error = :error " +
            "WHERE taskId = :taskId AND status = 'QUEUED'",
    )
    suspend fun updateQueuedSubtasks(taskId: String, status: String, updatedAt: Long, error: String?)
}

@Dao
interface DispatcherMemoryDao {
    @Query("SELECT * FROM dispatcher_memory ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<DispatcherMemoryEntity>

    @Query(
        "SELECT * FROM dispatcher_memory WHERE projectId = :projectId " +
            "ORDER BY createdAt DESC LIMIT :limit",
    )
    suspend fun getForProject(projectId: String, limit: Int): List<DispatcherMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(memory: DispatcherMemoryEntity)

    @Query("DELETE FROM dispatcher_memory WHERE id = :id")
    suspend fun delete(id: String)
}
