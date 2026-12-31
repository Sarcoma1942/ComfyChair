package sh.hnet.comfychair.repository

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import sh.hnet.comfychair.ComfyUIClient
import sh.hnet.comfychair.R
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.cache.MediaCacheKey
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.storage.AppSettings
import sh.hnet.comfychair.storage.GalleryMetadataCache
import sh.hnet.comfychair.storage.KeptGallery
import sh.hnet.comfychair.storage.MediaStorageMode
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.DebugLogger
import sh.hnet.comfychair.util.GenerationOutputs
import sh.hnet.comfychair.util.Obfuscator
import sh.hnet.comfychair.viewmodel.GalleryItem

/**
 * Repository for managing gallery data with background preloading and caching.
 * This is a singleton that persists across activities.
 */
class GalleryRepository private constructor() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Application context for accessing settings and cache
    private var applicationContext: Context? = null

    // Accessor for shared client from ConnectionManager
    private val comfyUIClient: ComfyUIClient?
        get() = ConnectionManager.clientOrNull

    /**
     * Initialize with application context.
     * Called when needed to access settings/cache.
     */
    fun initialize(context: Context) {
        if (applicationContext == null) {
            applicationContext = context.applicationContext
        }
    }

    // Gallery data state
    private val _galleryItems = MutableStateFlow<List<GalleryItem>>(emptyList())
    val galleryItems: StateFlow<List<GalleryItem>> = _galleryItems.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    // Manual refresh triggered by user (pull-to-refresh) - shows indicator
    private val _isManualRefreshing = MutableStateFlow(false)
    val isManualRefreshing: StateFlow<Boolean> = _isManualRefreshing.asStateFlow()

    // Any refresh in progress (manual or background)
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _lastRefreshTime = MutableStateFlow(0L)
    val lastRefreshTime: StateFlow<Long> = _lastRefreshTime.asStateFlow()

    // Periodic refresh job
    private var periodicRefreshJob: Job? = null

    // Track if initial load has been done
    private var hasLoadedOnce = false

    // Track items being deleted to filter them from refresh results
    // Each job with its files in the output folder, whose listing would show them without the job
    private val pendingDeletions = mutableMapOf<String, List<String>>()

    companion object {
        private const val TAG = "GalleryRepo"

        @Volatile
        private var instance: GalleryRepository? = null

        private const val PERIODIC_REFRESH_INTERVAL_MS = 5 * 60 * 1000L // 5 minutes

        fun getInstance(): GalleryRepository {
            return instance ?: synchronized(this) {
                instance ?: GalleryRepository().also { instance = it }
            }
        }
    }

    /**
     * Start background preloading of gallery data.
     * Called after WebSocket connection is established, or when entering offline mode.
     */
    fun startBackgroundPreload() {
        val context = applicationContext
        val isOffline = context != null && AppSettings.isOfflineMode(context)

        // In online mode, require a client
        if (!isOffline && comfyUIClient == null) {
            return
        }

        if (_isLoading.value || _isRefreshing.value) {
            return
        }

        scope.launch {
            // Small delay to let UI settle after connection
            delay(500)
            loadGalleryInternal(isRefresh = false)
        }

        // Start periodic refresh only in online mode
        if (!isOffline) {
            startPeriodicRefresh()
        }
    }

    /**
     * Start periodic background refresh
     */
    private fun startPeriodicRefresh() {
        periodicRefreshJob?.cancel()
        periodicRefreshJob = scope.launch {
            while (true) {
                delay(PERIODIC_REFRESH_INTERVAL_MS)
                if (comfyUIClient != null && !_isLoading.value && !_isRefreshing.value) {
                    loadGalleryInternal(isRefresh = true)
                }
            }
        }
    }

    /**
     * Stop periodic refresh (call when disconnecting)
     */
    fun stopPeriodicRefresh() {
        periodicRefreshJob?.cancel()
        periodicRefreshJob = null
    }

    /**
     * Manual refresh triggered by user (pull-to-refresh).
     * Clears the thumbnail cache and fetches fresh data from server.
     *
     * @param onComplete Callback with success status (true if refresh succeeded)
     */
    fun manualRefresh(onComplete: (Boolean) -> Unit = {}) {
        if (_isLoading.value || _isRefreshing.value) {
            onComplete(false)
            return
        }

        scope.launch {
            _isManualRefreshing.value = true

            // Clear thumbnail cache to force re-fetch
            MediaCache.clearForRefresh()

            val success = loadGalleryInternal(isRefresh = true)

            _isManualRefreshing.value = false
            onComplete(success)
        }
    }

    /**
     * Background refresh (silent, no indicator).
     * Called after generation completes, periodically, or when returning from other screens.
     */
    fun refresh() {
        if (_isLoading.value || _isRefreshing.value) {
            DebugLogger.d(TAG, "Refresh skipped - already in progress (loading=${_isLoading.value}, refreshing=${_isRefreshing.value})")
            return
        }

        if (comfyUIClient == null) {
            DebugLogger.w(TAG, "Refresh skipped - no client available")
            return
        }

        DebugLogger.d(TAG, "Starting background refresh")
        scope.launch {
            loadGalleryInternal(isRefresh = true)
        }
    }

    /**
     * Load gallery data in background.
     * @return true if load succeeded, false otherwise
     */
    private suspend fun loadGalleryInternal(isRefresh: Boolean): Boolean {
        val context = applicationContext
        val serverId = ConnectionManager.currentServerId

        // Check if in offline mode - load from cache instead
        if (context != null && AppSettings.isOfflineMode(context)) {
            return loadFromOfflineCache()
        }

        val client = comfyUIClient ?: run {
            return false
        }

        if (isRefresh) {
            _isRefreshing.value = true
        } else {
            _isLoading.value = true
        }

        try {
            val historyJson = withContext(Dispatchers.IO) {
                kotlin.coroutines.suspendCoroutine { continuation ->
                    client.fetchAllHistory { history ->
                        continuation.resumeWith(Result.success(history))
                    }
                }
            }

            if (historyJson == null) {
                // No history (the server asleep or starting): the kept gallery is still worth showing
                if (context != null && serverId != null && _galleryItems.value.isEmpty()) {
                    val kept = withContext(Dispatchers.IO) {
                        val gone = KeptGallery.gone(context, serverId)
                        KeptGallery.load(context, serverId).filter { (it.promptId to it.filename) !in gone }
                    }
                    if (kept.isNotEmpty()) _galleryItems.value = KeptGallery.merge(emptyList(), kept, emptySet())
                }
                _isLoading.value = false
                _isRefreshing.value = false
                return false
            }

            // Get pending deletions snapshot
            val deletionsSnapshot: Set<String>
            val filesLeaving: List<String>
            synchronized(pendingDeletions) {
                deletionsSnapshot = pendingDeletions.keys.toSet()
                filesLeaving = pendingDeletions.values.flatten()
            }

            var items = parseHistoryToGalleryItems(historyJson) + serverId?.let(sh.hnet.comfychair.util.WallMaker::kept).orEmpty() +
                serverId?.let(sh.hnet.comfychair.util.PictureTester::kept).orEmpty() +
                serverId?.let(sh.hnet.comfychair.util.AngleMaker::kept).orEmpty()

            // Each job's prompt, for the Gallery's search (the server forgets its history on a restart)
            if (context != null && serverId != null) {
                withContext(Dispatchers.IO) {
                    runCatching { sh.hnet.comfychair.storage.GalleryIndex.indexHistory(context, serverId, historyJson) }
                    runCatching { sh.hnet.comfychair.storage.GalleryTags.indexHistory(context, serverId, historyJson) }
                }
            }

            // Filter out pending deletions to prevent reappearing
            if (deletionsSnapshot.isNotEmpty()) {
                items = items.filter { it.promptId !in deletionsSnapshot }
            }

            // Earlier jobs the server forgot (ComfyUI restarted or slept): their saved files are still there
            if (context != null && serverId != null) {
                val server = items
                items = withContext(Dispatchers.IO) {
                    KeptGallery.merge(server, KeptGallery.load(context, serverId), deletionsSnapshot).also {
                        KeptGallery.save(context, serverId, it)
                    }
                }
            }

            // Files in the output folder that no job shows (made before the gallery was kept, or elsewhere)
            if (context != null && serverId != null) {
                val names = runCatching { sh.hnet.comfychair.util.ServerInputs.listOutput(client) }.getOrNull()
                val hidden = withContext(Dispatchers.IO) { KeptGallery.hidden(context, serverId) }
                if (names.isNullOrEmpty()) {
                    // No listing, or an empty one (a drive that isn't there): what was seen before stays
                    val earlier = _galleryItems.value.filter { it.promptId.startsWith(KeptGallery.OUTPUT_PREFIX) && it.filename !in hidden }
                    val gone = withContext(Dispatchers.IO) { KeptGallery.gone(context, serverId) }
                    items = KeptGallery.merge(items.filter { (it.promptId to it.filename) !in gone }, earlier, deletionsSnapshot)
                } else {
                    // Files deleted on the server leave the Gallery too
                    val known = items
                    val server = KeptGallery.withoutGone(known, names, sh.hnet.comfychair.util.ServerInputs::isListed)
                    withContext(Dispatchers.IO) {
                        val there = server.mapTo(HashSet()) { it.promptId to it.filename }
                        KeptGallery.setGone(context, serverId, known.filter { (it.promptId to it.filename) !in there })
                    }
                    items = KeptGallery.withOutputFolder(server, names, hidden + filesLeaving) {
                        sh.hnet.comfychair.util.ServerInputs.isVideoName(it)
                    }
                }
            }

            val previousCount = _galleryItems.value.size
            _galleryItems.value = items
            _lastRefreshTime.value = System.currentTimeMillis()
            hasLoadedOnce = true
            DebugLogger.d(TAG, "Gallery refresh complete: ${items.size} items (was $previousCount)")

            // Cache gallery metadata for offline mode, which needs storage on the device; the
            // memory modes leave no trace of the generation history on the device
            if (context != null && serverId != null &&
                AppSettings.getMediaStorageMode(context) == MediaStorageMode.DEVICE) {
                withContext(Dispatchers.IO) {
                    GalleryMetadataCache.saveMetadata(context, serverId, items)
                }
            }

            return true
        } catch (e: Exception) {
            DebugLogger.w(TAG, "Gallery refresh failed: ${Obfuscator.error(e)}")
            return false
        } finally {
            _isLoading.value = false
            _isRefreshing.value = false
        }
    }

    /**
     * Load gallery data from offline cache.
     * @return true if cache was loaded successfully, false otherwise
     */
    private fun loadFromOfflineCache(): Boolean {
        val context = applicationContext ?: return false
        val serverId = ConnectionManager.currentServerId ?: return false

        val cachedItems = GalleryMetadataCache.loadMetadata(context, serverId)
        if (cachedItems != null) {
            _galleryItems.value = cachedItems
            _lastRefreshTime.value = GalleryMetadataCache.getCacheTimestamp(context, serverId)
            hasLoadedOnce = true
            DebugLogger.d(TAG, "Gallery loaded from offline cache: ${cachedItems.size} items")
            return true
        }

        DebugLogger.w(TAG, "No offline cache available for gallery")
        return false
    }

    /**
     * Check if gallery data is available (has been loaded at least once)
     */
    fun hasData(): Boolean = hasLoadedOnce && _galleryItems.value.isNotEmpty()

    // Deletions: jobs leave the gallery at once; one deletion at a time waits for its Undo before reaching the server

    /** A deletion waiting for its Undo, for the gallery's snackbar. */
    data class UndoableDeletion(val id: Long, val itemCount: Int)

    private class PendingRemoval(val id: Long, val promptIds: Set<String>, val removed: List<IndexedValue<GalleryItem>>)

    private var pendingRemoval: PendingRemoval? = null
    private var nextRemovalId = 0L
    private val _undoableDeletion = MutableStateFlow<UndoableDeletion?>(null)
    val undoableDeletion: StateFlow<UndoableDeletion?> = _undoableDeletion.asStateFlow()

    /**
     * Take jobs out of the gallery, to be deleted on the server once their Undo is over ([commitDeletion], or the next
     * deletion). A deletion still waiting is sent first. False without a connection: nothing could reach the server.
     */
    @Synchronized
    fun deleteWithUndo(promptIds: Set<String>): Boolean {
        if (promptIds.isEmpty()) return true
        if (comfyUIClient == null) return false
        commitPendingDeletion()
        val removed = takeOut(promptIds)
        val removal = PendingRemoval(++nextRemovalId, promptIds, removed)
        pendingRemoval = removal
        _undoableDeletion.value = UndoableDeletion(removal.id, removed.size.coerceAtLeast(promptIds.size))
        return true
    }

    /** Bring back the items of a deletion that hasn't reached the server yet, where they were. */
    @Synchronized
    fun undoDeletion(id: Long) {
        val removal = pendingRemoval?.takeIf { it.id == id } ?: return
        pendingRemoval = null
        _undoableDeletion.value = null
        synchronized(pendingDeletions) { pendingDeletions.keys.removeAll(removal.promptIds) }
        val items = _galleryItems.value.toMutableList()
        // In ascending order, each goes back to its old position
        removal.removed.forEach { items.add(it.index.coerceAtMost(items.size), it.value) }
        _galleryItems.value = items
    }

    /** A deletion's Undo is over: send it to the server. */
    @Synchronized
    fun commitDeletion(id: Long) {
        if (pendingRemoval?.id == id) commitPendingDeletion()
    }

    /** Send the deletion waiting for its Undo, if any, to the server. */
    @Synchronized
    fun commitPendingDeletion() {
        val removal = pendingRemoval ?: return
        pendingRemoval = null
        _undoableDeletion.value = null
        deleteOnServer(removal.promptIds, removal.removed.map { it.value })
    }

    /** Delete jobs on the server now (their Undo, if any, was offered elsewhere); they leave the gallery at once. */
    fun deleteNow(promptIds: Set<String>) {
        if (promptIds.isEmpty()) return
        deleteOnServer(promptIds, takeOut(promptIds).map { it.value })
    }

    /** Jobs out of the gallery, kept out of refreshes until their deletion is settled; returns what was removed. */
    private fun takeOut(promptIds: Set<String>): List<IndexedValue<GalleryItem>> {
        val items = _galleryItems.value
        synchronized(pendingDeletions) {
            promptIds.forEach { id -> pendingDeletions[id] = KeptGallery.listedFiles(items.filter { it.promptId == id }) }
        }
        _galleryItems.value = items.filter { it.promptId !in promptIds }
        return items.withIndex().filter { it.value.promptId in promptIds }
    }

    /**
     * Delete jobs on the server and drop their media from the cache. Jobs that couldn't be deleted are still on the
     * server: the user is told and the gallery is refreshed, so they come back.
     */
    private fun deleteOnServer(promptIds: Set<String>, items: List<GalleryItem>) {
        sh.hnet.comfychair.util.WallMaker.forget(promptIds)
        sh.hnet.comfychair.util.PictureTester.forget(promptIds)
        sh.hnet.comfychair.util.AngleMaker.forget(promptIds)
        scope.launch {
            val client = comfyUIClient
            var failed = 0
            // Output-folder files have no job to delete: hidden from the gallery instead (the file stays on the server)
            val folderIds = promptIds.filter { it.startsWith(KeptGallery.OUTPUT_PREFIX) }
            val ctx = applicationContext
            val sid = ConnectionManager.currentServerId
            if (folderIds.isNotEmpty() && ctx != null && sid != null) {
                withContext(Dispatchers.IO) { KeptGallery.hide(ctx, sid, folderIds.map { it.removePrefix(KeptGallery.OUTPUT_PREFIX) }) }
            }
            try {
                for (promptId in promptIds) {
                    if (promptId.startsWith(KeptGallery.OUTPUT_PREFIX)) continue
                    val success = client != null && withContext(Dispatchers.IO) {
                        kotlin.coroutines.suspendCoroutine { continuation ->
                            client.deleteHistoryItem(promptId) { continuation.resumeWith(Result.success(it)) }
                        }
                    }
                    if (success) {
                        val gone = items.filter { it.promptId == promptId }
                        gone.forEach { MediaCache.evict(MediaCacheKey(it.promptId, it.filename)) }
                        // Its files stay in the output folder, whose listing would bring them back without their job
                        val files = KeptGallery.listedFiles(gone)
                        if (files.isNotEmpty() && ctx != null && sid != null) {
                            withContext(Dispatchers.IO) { KeptGallery.hide(ctx, sid, files) }
                        }
                    } else {
                        failed++
                    }
                }
            } finally {
                synchronized(pendingDeletions) { pendingDeletions.keys.removeAll(promptIds) }
            }
            // Deleted jobs leave the kept gallery too, so they don't come back after a server restart
            val context = applicationContext
            val serverId = ConnectionManager.currentServerId
            if (context != null && serverId != null) {
                withContext(Dispatchers.IO) {
                    KeptGallery.save(context, serverId, KeptGallery.load(context, serverId).filter { it.promptId !in promptIds })
                }
            }
            if (failed > 0) {
                DebugLogger.w(TAG, "$failed of ${promptIds.size} deletions failed")
                applicationContext?.let { context ->
                    withContext(Dispatchers.Main) {
                        val message = if (promptIds.size == 1) R.string.error_history_item_delete else R.string.error_some_items_failed_to_delete
                        AppErrors.report(context, message)
                    }
                }
                refresh()
            }
        }
    }

    /**
     * Clear cached data (for logout/disconnect)
     * Note: Uses MediaCache.reset() to preserve disk cache for offline mode.
     * User can still clear disk cache manually via Settings → Clear Cache.
     */
    fun clearCache() {
        DebugLogger.i(TAG, "Clearing cache")
        _galleryItems.value = emptyList()
        _lastRefreshTime.value = 0L
        hasLoadedOnce = false
        synchronized(pendingDeletions) {
            pendingDeletions.clear()
        }
        // A deletion waiting for Undo belongs to the session that ends: dropped, not sent
        synchronized(this) {
            pendingRemoval = null
            _undoableDeletion.value = null
        }
        stopPeriodicRefresh()
        // Clear media cache (preserves disk cache for offline mode)
        MediaCache.reset()
    }

    /**
     * Reset repository state (for logout/disconnect).
     * Called by ConnectionManager when disconnecting.
     */
    fun reset() {
        DebugLogger.i(TAG, "Resetting repository")
        clearCache()
    }

    /**
     * Parse history JSON to gallery items.
     * Does NOT fetch bitmaps - those are loaded lazily via MediaCache.
     */
    private fun parseHistoryToGalleryItems(historyJson: JSONObject): List<GalleryItem> {
        val items = mutableListOf<GalleryItem>()
        var index = 0

        val promptIds = historyJson.keys()
        while (promptIds.hasNext()) {
            val promptId = promptIds.next()
            val promptHistory = historyJson.optJSONObject(promptId) ?: continue
            val outputs = promptHistory.optJSONObject("outputs") ?: continue
            // When the job ran: the latest timestamp among its status messages (execution_start/success)
            val time = promptHistory.optJSONObject("status")?.optJSONArray("messages")?.let { messages ->
                (0 until messages.length()).maxOfOrNull { i ->
                    messages.optJSONArray(i)?.optJSONObject(1)?.optLong("timestamp") ?: 0L
                }
            } ?: 0L

            // The gallery lists every file, temporary previews included
            for (output in GenerationOutputs.parse(outputs, promptId, preferSaved = false)) {
                // An H3 still's one-frame clip: its picture is shown instead
                if (output.isVideo && output.filename.contains(sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel.STILL_CLIP_PREFIX)) continue
                // Kept for a storyboard's next scene to carry on from
                if (output.subfolder == sh.hnet.comfychair.model.FilmGraph.TAIL_FOLDER) continue
                // Tiny previews have a page of their own
                if (output.subfolder == sh.hnet.comfychair.model.PreviewGraph.FOLDER) continue
                // So do the walls of pictures and the tests; those kept come from there
                if (output.subfolder == sh.hnet.comfychair.model.WallGraph.FOLDER) continue
                if (output.subfolder == sh.hnet.comfychair.model.AngleGraph.FOLDER) continue
                items.add(GalleryItem(
                    promptId = promptId,
                    filename = output.filename,
                    subfolder = output.subfolder,
                    type = output.type,
                    isVideo = output.isVideo,
                    index = index++,
                    time = time
                ))
            }
        }

        // Newest first: by when the job ran (the history's own order isn't always that, e.g. after a restart),
        // then by the history's order
        return items.sortedWith(compareByDescending<GalleryItem> { it.time }.thenByDescending { it.index })
    }
}
