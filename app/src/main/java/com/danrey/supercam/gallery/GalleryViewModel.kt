package com.danrey.supercam.gallery

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.danrey.supercam.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class GalleryFilter(val label: String) {
    ALL("Semua"), PHOTO("Foto"), VIDEO("Video"), LIVE("Live"), FAV("Favorit")
}

class GalleryViewModel(private val app: Application) : AndroidViewModel(app) {

    private val repo = SettingsRepository(app)
    private val _items = MutableStateFlow<List<MediaItem>>(emptyList())
    private val _filter = MutableStateFlow(GalleryFilter.ALL)

    val filter: StateFlow<GalleryFilter> = _filter.asStateFlow()

    val favorites: StateFlow<Set<String>> = repo.settings
        .map { it.favorites }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val visible: StateFlow<List<MediaItem>> = combine(_items, _filter, favorites) { items, f, fav ->
        when (f) {
            GalleryFilter.ALL -> items
            GalleryFilter.PHOTO -> items.filter { !it.isVideo }
            GalleryFilter.VIDEO -> items.filter { it.isVideo }
            GalleryFilter.LIVE -> items.filter { it.isLive }
            GalleryFilter.FAV -> items.filter { it.key in fav }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setFilter(f: GalleryFilter) { _filter.value = f }

    fun refresh() {
        viewModelScope.launch {
            _items.value = withContext(Dispatchers.IO) {
                runCatching { MediaRepository.query(app) }.getOrDefault(emptyList())
            }
        }
    }

    fun toggleFavorite(item: MediaItem) {
        viewModelScope.launch { repo.toggleFavorite(item.key) }
    }

    /** Berkas dibuat oleh aplikasi ini, jadi bisa dihapus langsung tanpa dialog sistem. */
    fun delete(item: MediaItem, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { app.contentResolver.delete(item.uri, null, null) > 0 }.getOrDefault(false)
            }
            if (ok) _items.update { list -> list.filter { it.id != item.id } }
            onResult(ok)
        }
    }
}
