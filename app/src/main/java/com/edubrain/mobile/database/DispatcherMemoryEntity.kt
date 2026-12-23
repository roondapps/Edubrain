package com.edubrain.mobile.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "dispatcher_memory",
    indices = [Index(value = ["type", "projectId"])],
)
data class DispatcherMemoryEntity(
    @PrimaryKey val id: String,
    val type: String,
    val content: String,
    val projectId: String?,
    val createdAt: Long,
)

enum class DispatcherMemoryType {
    CONVERSATION,
    PROJECT,
    TASK,
    USER_PREFERENCE,
    KNOWLEDGE,
}
