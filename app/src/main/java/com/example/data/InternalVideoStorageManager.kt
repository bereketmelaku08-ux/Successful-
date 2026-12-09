package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class CopiedVideoMetadata(
    val title: String,
    val fileName: String,
    val internalVideoPath: String,
    val thumbnailPath: String?,
    val mimeType: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int
)

class InternalVideoStorageManager(private val context: Context) {

    private val videosDir: File
        get() = File(context.filesDir, "vault_videos").apply { if (!exists()) mkdirs() }

    private val thumbsDir: File
        get() = File(context.filesDir, "vault_thumbs").apply { if (!exists()) mkdirs() }

    suspend fun copyVideoToInternalStorage(sourceUri: Uri): Result<CopiedVideoMetadata> =
        withContext(Dispatchers.IO) {
            var targetVideoFile: File? = null
            var targetThumbFile: File? = null
            try {
                val resolver = context.contentResolver
                val mimeType = resolver.getType(sourceUri) ?: "video/mp4"
                val originalName = queryDisplayName(sourceUri)
                val extension = resolveExtension(originalName, mimeType)
                val uniqueId = UUID.randomUUID().toString()
                val storedFileName = "vid_$uniqueId.$extension"
                val destFile = File(videosDir, storedFileName)
                targetVideoFile = destFile

                resolver.openInputStream(sourceUri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val bytesRead = input.read(buffer)
                            if (bytesRead <= 0) break
                            output.write(buffer, 0, bytesRead)
                        }
                        output.flush()
                    }
                } ?: return@withContext Result.failure(IllegalStateException("Unable to open video stream"))

                if (!destFile.exists() || destFile.length() == 0L) {
                    destFile.delete()
                    return@withContext Result.failure(IllegalStateException("Copied video file is empty"))
                }

                val extracted = extractVideoMetadataAndThumbnail(destFile, uniqueId)
                targetThumbFile = extracted.thumbnailPath?.let { File(it) }

                val cleanTitle = originalName
                    ?.substringBeforeLast('.')
                    ?.takeIf { it.isNotBlank() }
                    ?: "Video_${uniqueId.take(6)}"

                Result.success(
                    CopiedVideoMetadata(
                        title = cleanTitle,
                        fileName = storedFileName,
                        internalVideoPath = destFile.absolutePath,
                        thumbnailPath = extracted.thumbnailPath,
                        mimeType = mimeType,
                        durationMs = extracted.durationMs,
                        fileSizeBytes = destFile.length(),
                        width = extracted.width,
                        height = extracted.height
                    )
                )
            } catch (e: Exception) {
                targetVideoFile?.delete()
                targetThumbFile?.delete()
                Result.failure(e)
            }
        }

    fun deleteStoredFiles(internalVideoPath: String, thumbnailPath: String?) {
        runCatching { File(internalVideoPath).delete() }
        if (!thumbnailPath.isNullOrBlank()) {
            runCatching { File(thumbnailPath).delete() }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun resolveExtension(displayName: String?, mimeType: String): String {
        val fromName = displayName?.substringAfterLast('.', "")?.lowercase()
        if (!fromName.isNullOrBlank() && fromName.length <= 5 && fromName.all { it.isLetterOrDigit() }) {
            return fromName
        }
        return MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)?.lowercase() ?: "mp4"
    }

    private data class ExtractedInfo(
        val durationMs: Long,
        val width: Int,
        val height: Int,
        val thumbnailPath: String?
    )

    private fun extractVideoMetadataAndThumbnail(videoFile: File, uniqueId: String): ExtractedInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0

            val seekTimeUs = if (durationMs > 2_000L) 1_000_000L else (durationMs * 500L)
            val frame = retriever.getFrameAtTime(
                seekTimeUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            ) ?: retriever.getFrameAtTime(0L)

            val thumbPath = frame?.let { bmp ->
                saveThumbnail(bmp, uniqueId).also {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            ExtractedInfo(
                durationMs = durationMs,
                width = width,
                height = height,
                thumbnailPath = thumbPath
            )
        } catch (_: Exception) {
            ExtractedInfo(durationMs = 0L, width = 0, height = 0, thumbnailPath = null)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun saveThumbnail(source: Bitmap, uniqueId: String): String? {
        return runCatching {
            val maxDim = 640
            val scale = minOf(
                1f,
                maxDim.toFloat() / maxOf(source.width, 1),
                maxDim.toFloat() / maxOf(source.height, 1)
            )
            val scaledBitmap = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    source,
                    (source.width * scale).toInt().coerceAtLeast(1),
                    (source.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                source
            }
            val thumbFile = File(thumbsDir, "thumb_$uniqueId.jpg")
            FileOutputStream(thumbFile).use { out ->
                scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            if (scaledBitmap !== source && !scaledBitmap.isRecycled) {
                scaledBitmap.recycle()
            }
            thumbFile.absolutePath
        }.getOrNull()
    }
}
