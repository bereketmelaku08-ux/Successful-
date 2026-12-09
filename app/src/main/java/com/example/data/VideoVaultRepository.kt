package com.example.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class ImportSummary(
    val importedCount: Int,
    val failedCount: Int
)

class VideoVaultRepository(
    private val dao: VaultVideoDao,
    private val storageManager: InternalVideoStorageManager
) {
    val allVideos: Flow<List<VaultVideoEntity>> = dao.observeAllVideos()

    fun observeVideoById(id: Long): Flow<VaultVideoEntity?> = dao.observeVideoById(id)

    suspend fun getVideoById(id: Long): VaultVideoEntity? = dao.getVideoById(id)

    suspend fun importVideos(
        uris: List<Uri>,
        onProgress: (completed: Int, total: Int) -> Unit
    ): ImportSummary {
        var imported = 0
        var failed = 0
        val total = uris.size
        onProgress(0, total)

        uris.forEachIndexed { index, uri ->
            val result = storageManager.copyVideoToInternalStorage(uri)
            result.onSuccess { meta ->
                dao.insertVideo(
                    VaultVideoEntity(
                        title = meta.title,
                        fileName = meta.fileName,
                        internalVideoPath = meta.internalVideoPath,
                        thumbnailPath = meta.thumbnailPath,
                        mimeType = meta.mimeType,
                        durationMs = meta.durationMs,
                        fileSizeBytes = meta.fileSizeBytes,
                        width = meta.width,
                        height = meta.height
                    )
                )
                imported++
            }.onFailure {
                failed++
            }
            onProgress(index + 1, total)
        }
        return ImportSummary(importedCount = imported, failedCount = failed)
    }

    suspend fun toggleFavorite(videoId: Long, currentFavorite: Boolean) {
        dao.updateFavorite(videoId, !currentFavorite)
    }

    suspend fun renameVideo(videoId: Long, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isNotEmpty()) {
            dao.updateTitle(videoId, trimmed)
        }
    }

    suspend fun deleteVideo(video: VaultVideoEntity) {
        dao.deleteById(video.id)
        withContext(Dispatchers.IO) {
            storageManager.deleteStoredFiles(video.internalVideoPath, video.thumbnailPath)
        }
    }
}
