package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultVideoDao {
    @Query("SELECT * FROM vault_videos ORDER BY importedAt DESC")
    fun observeAllVideos(): Flow<List<VaultVideoEntity>>

    @Query("SELECT * FROM vault_videos WHERE id = :id")
    fun observeVideoById(id: Long): Flow<VaultVideoEntity?>

    @Query("SELECT * FROM vault_videos WHERE id = :id")
    suspend fun getVideoById(id: Long): VaultVideoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVideo(video: VaultVideoEntity): Long

    @Query("UPDATE vault_videos SET title = :title WHERE id = :id")
    suspend fun updateTitle(id: Long, title: String)

    @Query("UPDATE vault_videos SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun updateFavorite(id: Long, isFavorite: Boolean)

    @Query("DELETE FROM vault_videos WHERE id = :id")
    suspend fun deleteById(id: Long)
}
