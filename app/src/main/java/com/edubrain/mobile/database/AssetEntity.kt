package com.edubrain.mobile.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Metadata for a reusable local media asset. File bytes stay in app storage. */
@Entity(tableName = "assets")
data class AssetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val filePath: String,
    val characterId: String?,
    val tags: String,
    val notes: String,
    val createdAt: Long,
    val updatedAt: Long,
)
