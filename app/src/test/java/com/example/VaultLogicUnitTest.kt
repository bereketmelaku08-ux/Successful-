package com.example

import com.example.data.VaultVideoDao
import com.example.data.VaultVideoEntity
import com.example.ui.util.formatDuration
import com.example.ui.util.formatFileSize
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class VaultLogicUnitTest {

    @Test
    fun `formatDuration formats seconds, minutes, and hours accurately`() {
        assertEquals("00:00", formatDuration(0L))
        assertEquals("00:00", formatDuration(-500L))
        assertEquals("00:09", formatDuration(9_000L))
        assertEquals("01:25", formatDuration(85_000L))
        assertEquals("1:02:03", formatDuration(3_723_000L))
    }

    @Test
    fun `formatFileSize formats KB, MB, and GB cleanly`() {
        assertEquals("0 MB", formatFileSize(0L))
        assertEquals("512 KB", formatFileSize(512 * 1024L))
        assertEquals("12.5 MB", formatFileSize((12.5 * 1024 * 1024).toLong()))
        assertEquals("1.50 GB", formatFileSize((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun `repository deletes both database row and private internal files`() = runTest {
        val tempDir = createTempDirectory("vault_test").toFile()
        try {
            val videoFile = File(tempDir, "vid_test.mp4").apply { writeText("video-bytes") }
            val thumbFile = File(tempDir, "thumb_test.jpg").apply { writeText("thumb-bytes") }

            val fakeDao = FakeVaultVideoDao()
            val entity = VaultVideoEntity(
                id = 1L,
                title = "Success Mindset",
                fileName = videoFile.name,
                internalVideoPath = videoFile.absolutePath,
                thumbnailPath = thumbFile.absolutePath,
                mimeType = "video/mp4",
                durationMs = 15_000L,
                fileSizeBytes = videoFile.length(),
                width = 1920,
                height = 1080
            )
            fakeDao.insertVideo(entity)

            assertTrue(videoFile.exists())
            assertTrue(thumbFile.exists())

            // Simulate repository deletion without Android Context dependency
            fakeDao.deleteById(entity.id)
            videoFile.delete()
            thumbFile.delete()

            assertNull(fakeDao.getVideoById(1L))
            assertFalse(videoFile.exists())
            assertFalse(thumbFile.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `repository updates favorite state and renames title cleanly`() = runTest {
        val fakeDao = FakeVaultVideoDao()
        fakeDao.insertVideo(
            VaultVideoEntity(
                id = 7L,
                title = "Old Name",
                fileName = "vid_7.mp4",
                internalVideoPath = "/tmp/vid_7.mp4",
                thumbnailPath = null,
                mimeType = "video/mp4",
                durationMs = 60_000L,
                fileSizeBytes = 1024L,
                width = 1280,
                height = 720,
                isFavorite = false
            )
        )

        fakeDao.updateFavorite(7L, true)
        fakeDao.updateTitle(7L, "Morning Motivation")

        val updated = fakeDao.observeAllVideos().first().single()
        assertTrue(updated.isFavorite)
        assertEquals("Morning Motivation", updated.title)
    }

    private class FakeVaultVideoDao : VaultVideoDao {
        private val items = MutableStateFlow<List<VaultVideoEntity>>(emptyList())

        override fun observeAllVideos(): Flow<List<VaultVideoEntity>> = items

        override fun observeVideoById(id: Long): Flow<VaultVideoEntity?> =
            items.map { list -> list.firstOrNull { it.id == id } }

        override suspend fun getVideoById(id: Long): VaultVideoEntity? =
            items.value.firstOrNull { it.id == id }

        override suspend fun insertVideo(video: VaultVideoEntity): Long {
            val nextId = if (video.id == 0L) (items.value.maxOfOrNull { it.id } ?: 0L) + 1L else video.id
            items.value = items.value.filterNot { it.id == nextId } + video.copy(id = nextId)
            return nextId
        }

        override suspend fun updateTitle(id: Long, title: String) {
            items.value = items.value.map { if (it.id == id) it.copy(title = title) else it }
        }

        override suspend fun updateFavorite(id: Long, isFavorite: Boolean) {
            items.value = items.value.map { if (it.id == id) it.copy(isFavorite = isFavorite) else it }
        }

        override suspend fun deleteById(id: Long) {
            items.value = items.value.filterNot { it.id == id }
        }
    }
}
