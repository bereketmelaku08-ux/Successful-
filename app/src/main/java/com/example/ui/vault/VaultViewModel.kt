package com.example.ui.vault

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.InternalVideoStorageManager
import com.example.data.VaultDatabase
import com.example.data.VaultVideoEntity
import com.example.data.VideoVaultRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class VaultFilter {
    ALL,
    FAVORITES,
    RECENT
}

enum class VaultViewMode {
    GRID,
    LIST
}

data class ImportProgressState(
    val isImporting: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0
)

data class VaultUiState(
    val videos: List<VaultVideoEntity> = emptyList(),
    val allVideos: List<VaultVideoEntity> = emptyList(),
    val totalVideoCount: Int = 0,
    val totalStorageBytes: Long = 0L,
    val searchQuery: String = "",
    val activeFilter: VaultFilter = VaultFilter.ALL,
    val viewMode: VaultViewMode = VaultViewMode.GRID,
    val importProgress: ImportProgressState = ImportProgressState()
)

class VaultViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: VideoVaultRepository = VideoVaultRepository(
        dao = VaultDatabase.getInstance(application).vaultVideoDao(),
        storageManager = InternalVideoStorageManager(application)
    )

    private val searchQuery = MutableStateFlow("")
    private val activeFilter = MutableStateFlow(VaultFilter.ALL)
    private val viewMode = MutableStateFlow(VaultViewMode.GRID)
    private val importProgress = MutableStateFlow(ImportProgressState())

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<VaultUiState> = combine(
        repository.allVideos,
        searchQuery,
        activeFilter,
        viewMode,
        importProgress
    ) { allVideos, query, filter, mode, progress ->
        val filteredByCategory = when (filter) {
            VaultFilter.ALL -> allVideos
            VaultFilter.FAVORITES -> allVideos.filter { it.isFavorite }
            VaultFilter.RECENT -> allVideos.take(15)
        }
        val trimmedQuery = query.trim()
        val finalVideos = if (trimmedQuery.isEmpty()) {
            filteredByCategory
        } else {
            filteredByCategory.filter {
                it.title.contains(trimmedQuery, ignoreCase = true)
            }
        }
        VaultUiState(
            videos = finalVideos,
            allVideos = allVideos,
            totalVideoCount = allVideos.size,
            totalStorageBytes = allVideos.sumOf { it.fileSizeBytes },
            searchQuery = query,
            activeFilter = filter,
            viewMode = mode,
            importProgress = progress
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VaultUiState()
    )

    fun observeVideo(videoId: Long) = repository.observeVideoById(videoId)

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onFilterSelected(filter: VaultFilter) {
        activeFilter.value = filter
    }

    fun onToggleViewMode() {
        viewMode.update { if (it == VaultViewMode.GRID) VaultViewMode.LIST else VaultViewMode.GRID }
    }

    fun importVideos(uris: List<Uri>) {
        if (uris.isEmpty() || importProgress.value.isImporting) return
        viewModelScope.launch {
            importProgress.value = ImportProgressState(
                isImporting = true,
                completed = 0,
                total = uris.size
            )
            val summary = repository.importVideos(uris) { completed, total ->
                importProgress.value = ImportProgressState(
                    isImporting = true,
                    completed = completed,
                    total = total
                )
            }
            importProgress.value = ImportProgressState()

            val context = getApplication<Application>()
            val message = when {
                summary.importedCount > 0 && summary.failedCount == 0 ->
                    context.getString(R.string.import_success_message, summary.importedCount)
                summary.importedCount > 0 && summary.failedCount > 0 ->
                    context.getString(
                        R.string.import_partial_message,
                        summary.importedCount,
                        summary.failedCount
                    )
                else -> context.getString(R.string.import_failed_message)
            }
            _events.emit(message)
        }
    }

    fun toggleFavorite(video: VaultVideoEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(video.id, video.isFavorite)
        }
    }

    fun renameVideo(videoId: Long, newTitle: String) {
        viewModelScope.launch {
            repository.renameVideo(videoId, newTitle)
        }
    }

    fun deleteVideo(video: VaultVideoEntity) {
        viewModelScope.launch {
            repository.deleteVideo(video)
            val message = getApplication<Application>().getString(R.string.video_deleted_message)
            _events.emit(message)
        }
    }
}
