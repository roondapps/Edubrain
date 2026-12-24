package com.edubrain.mobile.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "video_projects")
data class VideoProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val draftJson: String,
    val createdAt: Long,
    val updatedAt: Long,
)
