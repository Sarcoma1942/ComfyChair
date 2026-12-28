package sh.hnet.comfychair.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import sh.hnet.comfychair.R
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.cache.MediaCacheKey
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.CardFilter
import sh.hnet.comfychair.model.GallerySort
import sh.hnet.comfychair.repository.GalleryRepository
import sh.hnet.comfychair.storage.AppSettings
import sh.hnet.comfychair.storage.GalleryTags
import sh.hnet.comfychair.util.DebugLogger
import sh.hnet.comfychair.util.MediaExport

/**
 * Represents a gallery item (image or video).
 * Bitmaps are stored in MediaCache, not in this data class.
 */
data class GalleryItem(
    val promptId: String,
    val filename: String,
    val subfolder: String,
    val type: String,
    val isVideo: Boolean,
    val index: Int = 0, // For sorting
    // When the job finished (ms since 1970), from the server's history; 0 when unknown (output-folder files)
    val time: Long = 0
) {
    /** Create a cache key for this item */
    fun toCacheKey() = MediaCacheKey(promptId, filename)
}

/**
 * UI state for the Gallery screen
 */
/** Which items the Gallery shows */
enum class GalleryFilter { ALL, PICTURES, VIDEOS, FAVOURITES }

data class GalleryUiState(
    val items: List<GalleryItem> = emptyList(),
    val totalCount: Int = 0,
    val filter: GalleryFilter = GalleryFilter.ALL,
    val query: String = "",
    val favourites: Set<String> = emptySet(),
    /** The cards it's narrowed down to, and what else there is to pick */
    val cards: CardFilter = CardFilter(),
    val choices: CardFilter.Choices = CardFilter.Choices(emptyMap(), emptyList(), emptyMap()),
    /** How many items there are whatever their cards, and how many of them have cards to go by */
    val shownBefore: Int = 0,
    val sortedCount: Int = 0,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val selectedItems: Set<String> = emptySet(), // Set of "${promptId}_${filename}" keys
    val isSelectionMode: Boolean = false
)

/**
 * Events emitted by gallery operations
 */
sealed class GalleryEvent {
    data class ShowToast(val messageResId: Int) : GalleryEvent()
    data class ShowMedia(val item: GalleryItem, val bitmap: Bitmap?, val videoUri: Uri?) : GalleryEvent()
}

/**
 * ViewModel for the Gallery screen.
 * Uses GalleryRepository for data management and background loading.
 */
class GalleryViewModel : ViewModel() {

    // Constants
    companion object {
        private const val TAG = "Gallery"
    }

    // State
    private val repository = GalleryRepository.getInstance()

    // Selection state (local to this ViewModel)
    private val _selectedItems = MutableStateFlow<Set<String>>(emptySet())
    private val _isSelectionMode = MutableStateFlow(false)

    // Search and filter
    private val _filter = MutableStateFlow(GalleryFilter.ALL)
    private val _query = MutableStateFlow("")

    private val _cards = MutableStateFlow(CardFilter())

    private val _sort = MutableStateFlow(GallerySort.NEWEST)
    val sort: StateFlow<GallerySort> = _sort.asStateFlow()

    /** The order kept from last time. */
    fun loadSort(context: Context) { _sort.value = AppSettings.getGallerySort(context) }

    fun onSortChange(context: Context, sort: GallerySort) {
        _sort.value = sort
        AppSettings.setGallerySort(context, sort)
    }

    /** How many older files are still to be looked at for their cards */
    val unread: StateFlow<Int> = GalleryTags.unread

    fun onCardsChange(cards: CardFilter) { _cards.value = cards }

    /** Looks into files whose cards aren't known, for as long as the Gallery is open. */
    suspend fun readFiles(context: Context) = repository.galleryItems.collectLatest { items ->
        val serverId = ConnectionManager.currentServerId ?: return@collectLatest
        GalleryTags.ensureLoaded(context, serverId)
        val client = ConnectionManager.clientOrNull ?: return@collectLatest
        if (!AppSettings.isOfflineMode(context)) GalleryTags.readFiles(context, serverId, client, items)
    }

    fun onFilterChange(filter: GalleryFilter) { _filter.value = filter }
    fun onQueryChange(query: String) { _query.value = query }

    /** Mark the selection as favourites (or unmark it when it already is all favourites). */
    fun toggleFavouriteSelected(context: android.content.Context) {
        val serverId = sh.hnet.comfychair.connection.ConnectionManager.currentServerId ?: return
        sh.hnet.comfychair.storage.GalleryIndex.toggleFavourites(context, serverId, _selectedItems.value)
    }

    // Combine repository state with local selection state
    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<GalleryEvent>()
    val events: SharedFlow<GalleryEvent> = _events.asSharedFlow()

    init {
        // Observe repository state and combine with local selection state
        viewModelScope.launch {
            combine(
                combine(repository.galleryItems, _sort) { items, sort -> sort.of(items) },
                repository.isLoading,
                repository.isManualRefreshing,
                _selectedItems,
                _isSelectionMode
            ) { items, isLoading, isManualRefreshing, selectedItems, isSelectionMode ->
                GalleryUiState(
                    items = items,
                    isLoading = isLoading,
                    isRefreshing = isManualRefreshing, // Only show indicator for manual refresh
                    selectedItems = selectedItems,
                    isSelectionMode = isSelectionMode
                )
            }.combine(
                combine(_filter, _query, sh.hnet.comfychair.storage.GalleryIndex.favourites, sh.hnet.comfychair.storage.GalleryIndex.prompts) { f, q, fav, prompts ->
                    listOf(f, q, fav, prompts)
                }
            ) { state, extra ->
                @Suppress("UNCHECKED_CAST")
                val filter = extra[0] as GalleryFilter
                val query = extra[1] as String
                val q = query.trim()
                @Suppress("UNCHECKED_CAST")
                val favourites = extra[2] as Set<String>
                @Suppress("UNCHECKED_CAST")
                val prompts = extra[3] as Map<String, String>
                val shown = state.items.filter { item ->
                    when (filter) {
                        GalleryFilter.ALL -> true
                        GalleryFilter.PICTURES -> sh.hnet.comfychair.storage.GalleryIndex.isPicture(item)
                        GalleryFilter.VIDEOS -> !sh.hnet.comfychair.storage.GalleryIndex.isPicture(item)
                        GalleryFilter.FAVOURITES -> getItemKey(item) in favourites
                    } && (q.isEmpty() || prompts[item.promptId].orEmpty().contains(q, ignoreCase = true) ||
                        item.filename.contains(q, ignoreCase = true))
                }
                state.copy(items = shown, totalCount = state.items.size, filter = filter, query = query, favourites = favourites)
            }.combine(combine(_cards, GalleryTags.made, ::Pair)) { state, (cards, made) ->
                val madeWith = state.items.associateWith { made[it.promptId]?.of(it.filename) }
                state.copy(
                    items = if (cards.isEmpty) state.items else state.items.filter { cards.matches(madeWith[it]) },
                    cards = cards,
                    shownBefore = state.items.size,
                    choices = cards.choices(madeWith.values.filterNotNull()),
                    sortedCount = madeWith.values.count { it != null }
                )
            }.flowOn(Dispatchers.Default).collect { state ->
                _uiState.value = state
            }
        }
        // The selection keeps only what's still listed: a refresh may take selected items away (one coming back later
        // isn't selected again by itself), and with the last of them goes the selection mode
        viewModelScope.launch {
            repository.galleryItems.collect { items ->
                val selected = _selectedItems.value
                if (selected.isEmpty()) return@collect
                val listed = items.mapTo(HashSet()) { getItemKey(it) }
                val kept = selected.filterTo(HashSet()) { it in listed }
                if (kept.size != selected.size) {
                    _selectedItems.value = kept
                    if (kept.isEmpty()) _isSelectionMode.value = false
                }
            }
        }
    }

    fun initialize() {
        // MediaCache is used for all fetch operations
        // Repository is already initialized by GenerationViewModel
    }

    /**
     * Load gallery - delegates to repository.
     * If repository already has data, this will return immediately with cached data.
     * The repository handles background refreshing.
     */
    fun loadGallery() {
        DebugLogger.d(TAG, "Loading gallery")
        // Repository already has data from background preload, no need to reload
        // unless explicitly refreshed by user
        if (!repository.hasData()) {
            repository.refresh()
        }
    }

    /**
     * Manual refresh triggered by user (pull-to-refresh).
     * Shows the refresh indicator and displays a Toast on completion.
     */
    fun manualRefresh() {
        DebugLogger.i(TAG, "Manual refresh")
        repository.manualRefresh { success ->
            viewModelScope.launch {
                if (success) {
                    DebugLogger.d(TAG, "Refresh successful")
                    _events.emit(GalleryEvent.ShowToast(R.string.msg_gallery_refresh_success))
                } else {
                    DebugLogger.w(TAG, "Refresh failed")
                    _events.emit(GalleryEvent.ShowToast(R.string.error_gallery_refresh))
                }
            }
        }
    }

    /**
     * Background refresh (silent, no indicator).
     * Used when returning from other screens or after external changes.
     */
    fun refresh() {
        DebugLogger.d(TAG, "Background refresh")
        repository.refresh()
    }

    /** A deletion waiting for its Undo (the gallery's snackbar), or null. */
    val undoableDeletion: StateFlow<GalleryRepository.UndoableDeletion?> = repository.undoableDeletion

    fun undoDeletion(id: Long) = repository.undoDeletion(id)

    fun commitDeletion(id: Long) = repository.commitDeletion(id)

    fun commitPendingDeletion() = repository.commitPendingDeletion()

    // Selection mode functions

    private fun getItemKey(item: GalleryItem): String = "${item.promptId}_${item.filename}"

    fun toggleSelection(item: GalleryItem) {
        val key = getItemKey(item)
        val currentSelected = _selectedItems.value.toMutableSet()

        if (currentSelected.contains(key)) {
            currentSelected.remove(key)
        } else {
            currentSelected.add(key)
        }

        _selectedItems.value = currentSelected
        _isSelectionMode.value = currentSelected.isNotEmpty()
    }

    fun isItemSelected(item: GalleryItem): Boolean {
        return _selectedItems.value.contains(getItemKey(item))
    }

    fun clearSelection() {
        _selectedItems.value = emptySet()
        _isSelectionMode.value = false
    }

    fun enterSelectionMode() {
        _isSelectionMode.value = true
    }

    fun selectAll() {
        _selectedItems.value = uiState.value.items.map { getItemKey(it) }.toSet()
        _isSelectionMode.value = true
    }

    /**
     * Whether deleting the selection also deletes results that aren't selected: the server deletes whole jobs, so the
     * other results of a job with a selected result go too.
     */
    fun selectionDeletesOtherResults(): Boolean {
        val selected = getSelectedItems()
        val jobs = selected.map { it.promptId }.toSet()
        return uiState.value.items.count { it.promptId in jobs } > selected.size
    }

    /**
     * Delete the selected items' jobs (the server deletes whole jobs): they leave the gallery at once and reach the
     * server when their Undo is over.
     */
    fun deleteSelected() {
        val selectedItems = getSelectedItems()
        if (selectedItems.isEmpty()) return
        val promptIds = selectedItems.map { it.promptId }.toSet()
        if (!repository.deleteWithUndo(promptIds)) {
            viewModelScope.launch { _events.emit(GalleryEvent.ShowToast(R.string.error_history_item_delete)) }
        }
        clearSelection()
    }

    fun getSelectedItems(): List<GalleryItem> {
        val selectedKeys = _selectedItems.value
        return _uiState.value.items.filter { getItemKey(it) in selectedKeys }
    }

    fun saveSelectedToGallery(context: Context) {
        val selectedItems = getSelectedItems()
        if (selectedItems.isEmpty()) return

        viewModelScope.launch {
            val failCount = selectedItems.count { item ->
                val key = MediaCacheKey(item.promptId, item.filename)
                val saved = if (item.isVideo) {
                    MediaCache.fetchVideoBytes(key, item.subfolder, item.type)?.let { MediaExport.saveVideo(context, it) }
                } else {
                    MediaCache.fetchImage(key, item.subfolder, item.type)?.let { MediaExport.saveImage(context, it) }
                }
                saved != true
            }
            _events.emit(GalleryEvent.ShowToast(
                if (failCount == 0) R.string.msg_items_saved_to_gallery else R.string.error_some_items_failed_to_save
            ))
            clearSelection()
        }
    }

    fun shareSelected(context: Context) {
        val selectedItems = getSelectedItems()
        if (selectedItems.isEmpty()) return

        viewModelScope.launch {
            val uris = selectedItems.mapNotNull { item ->
                val key = MediaCacheKey(item.promptId, item.filename)
                if (item.isVideo) {
                    MediaCache.fetchVideoBytes(key, item.subfolder, item.type)?.let { MediaExport.shareFile(context, it) }
                } else {
                    MediaCache.fetchImage(key, item.subfolder, item.type)?.let { MediaExport.shareFile(context, it) }
                }
            }
            if (uris.isEmpty()) {
                _events.emit(GalleryEvent.ShowToast(R.string.error_share_items))
                return@launch
            }
            val mimeType = when {
                selectedItems.all { it.isVideo } -> "video/*"
                selectedItems.none { it.isVideo } -> "image/*"
                else -> "*/*"
            }
            MediaExport.startShare(context, uris, mimeType, context.getString(R.string.button_share))
            clearSelection()
        }
    }

}
