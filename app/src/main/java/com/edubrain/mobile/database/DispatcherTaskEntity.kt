package com.edubrain.mobile.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "dispatcher_tasks",
    indices = [Index(value = ["taskId", "updatedAt"])],
)
data class DispatcherTaskEntity(
    @PrimaryKey val id: String,
    val taskId: String,
    val subtaskId: String?,
    val title: String,
    val input: String,
    val output: String?,
    val status: String,
    val category: String,
    val priority: String,
    val dependencies: String,
    val timeoutMillis: Long,
    val modelName: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val error: String?,
    val warnings: String = "",
)
