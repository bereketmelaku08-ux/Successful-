package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "vault_videos")
data class VaultVideoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val fileName: String,
    val internalVideoPath: String,
    val thumbnailPath: String?,
    val mimeType: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val isFavorite: Boolean = false,
    val importedAt: Long = System.currentTimeMillis()
)
