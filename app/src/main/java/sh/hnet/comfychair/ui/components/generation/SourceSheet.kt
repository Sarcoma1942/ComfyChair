package sh.hnet.comfychair.ui.components.generation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import sh.hnet.comfychair.R
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.cache.MediaCacheKey
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.storage.AppSettings
import sh.hnet.comfychair.storage.ServerStorage
import sh.hnet.comfychair.ui.components.DurationBadge
import sh.hnet.comfychair.ui.components.rememberLazyBitmap
import sh.hnet.comfychair.util.AppError
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.ServerInputs

/** Opens the source sheet (spec §21) of a screen; [SourceSheet] shows it while open. */
@Stable
class SourcePickerState {
    var isOpen by mutableStateOf(false)
        private set

    fun open() { isOpen = true }
    fun close() { isOpen = false }
}

@Composable
fun rememberSourcePickerState(): SourcePickerState = remember { SourcePickerState() }

/**
 * The media cache key of a server file by its name in a workflow (the cache keys files by job; these have none): the folder and subfolder
 * in place of the job, the bare file name, which /view takes.
 */
fun serverInputKey(name: String): MediaCacheKey =
    ServerInputs.File(name).let { MediaCacheKey("${it.type}:${it.subfolder}", it.filename) }

private sealed interface Listing {
    data object Loading : Listing
    data object Offline : Listing
    data class Files(val files: List<ServerInputs.File>) : Listing
    data object Failed : Listing
}

/**
 * The source sheet: From device first (the system picker, as the source button opened before), then the server's
 * [video]s or images, newest first where the server tells it: the Gallery's, narrowed down by cards if need be, or those
 * in its input folder. Tapping a server file uses it ([onServer], by name, nothing uploaded); [current] is the server file in use, marked. One sheet for a screen's source and its
 * reference slots: the caller knows which one it opened for.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SourceSheet(
    state: SourcePickerState,
    video: Boolean,
    current: String?,
    onDevice: (Uri) -> Unit,
    onServer: (String) -> Unit,
    // Set, the device picker lets several files be chosen at once
    onDeviceMultiple: ((List<Uri>) -> Unit)? = null,
    // Set (with video), the device picker offers GIFs too, for a caller that makes them into clips
    allowGif: Boolean = false,
    // Set (with onDeviceMultiple), several server files can be ticked and added together, and the phone's gallery is
    // offered too, where a tap ticks one more
    onServerMultiple: ((List<String>) -> Unit)? = null
) {
    val deviceLauncher = rememberLauncherForActivityResult(VideoOrGif()) { uri ->
        uri?.let(onDevice)
    }
    val multipleLauncher = rememberLauncherForActivityResult(MultipleVideoOrGif()) { uris ->
        if (uris.isNotEmpty()) onDeviceMultiple?.invoke(uris)
    }
    val galleryLauncher = rememberLauncherForActivityResult(GalleryVideosAndGifs()) { uris ->
        if (uris.isNotEmpty()) onDeviceMultiple?.invoke(uris)
    }
    if (!state.isOpen) return

    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun dismiss(then: () -> Unit = {}) {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            state.close()
            then()
        }
    }
    val serverName = remember { ConnectionManager.currentServerId?.let { ServerStorage(context).getServer(it)?.name } }
    var listing by remember { mutableStateOf<Listing>(Listing.Loading) }
    var ticked by remember { mutableStateOf<List<String>>(emptyList()) }
    val failedMessage = stringResource(R.string.source_load_failed)
    val fromGallery = PickFrom.gallery
    val pick = rememberGalleryPick(video)
    val grid = rememberLazyGridState()
    LaunchedEffect(fromGallery, PickFrom.cards, PickFrom.sort) { grid.scrollToItem(0) }
    LaunchedEffect(fromGallery) {
        val client = ConnectionManager.clientOrNull
        if (client == null || AppSettings.isOfflineMode(context)) {
            listing = Listing.Offline
            return@LaunchedEffect
        }
        // The input folder is asked for once it's wanted
        if (fromGallery || listing is Listing.Files) return@LaunchedEffect
        listing = Listing.Loading
        listing = when (val result = ServerInputs.list(client, video)) {
            is ServerInputs.ListResult.Ok -> Listing.Files(result.files)
            is ServerInputs.ListResult.Failed -> {
                AppErrors.report(AppError(failedMessage, text = result.details))
                Listing.Failed
            }
        }
    }

    ModalBottomSheet(onDismissRequest = { state.close() }, sheetState = sheetState) {
        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f, fill = false).heightIn(max = pickerHeight())
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    SourceSheetHeader(video, serverName, listing == Listing.Offline, if (fromGallery) pick.items.size.takeUnless { pick.loading } else (listing as? Listing.Files)?.files?.size)
                    if (onServerMultiple != null) {
                        Text(
                            stringResource(R.string.source_several_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp)
                        )
                    }
                }
            }
            if (onServerMultiple != null) item {
                DeviceTile(R.string.source_from_gallery, ImageVector.vectorResource(R.drawable.ic_photo_library)) {
                    dismiss { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
                }
            }
            item {
                DeviceTile(if (onServerMultiple != null) R.string.source_from_files else R.string.source_from_device, ImageVector.vectorResource(R.drawable.ic_upload)) {
                    dismiss {
                        val type = if (video && allowGif) VIDEO_OR_GIF else if (video) "video/*" else "image/*"
                        if (onDeviceMultiple != null) multipleLauncher.launch(type) else deviceLauncher.launch(type)
                    }
                }
            }
            if (fromGallery && listing != Listing.Offline) {
                if (pick.items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        if (pick.loading) LoadingIndicator()
                        else Text(
                            stringResource(if (!PickFrom.cards.isEmpty) R.string.find_cards_none else if (video) R.string.source_empty_videos else R.string.source_empty_images),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                items(pick.items, key = { "${it.promptId}_${it.filename}" }) { item ->
                    val name = ServerInputs.nameOf(item.filename, item.subfolder, item.type)
                    GalleryTile(item, selected = name == current || name in ticked, ticking = onServerMultiple != null) {
                        if (onServerMultiple != null) ticked = if (name in ticked) ticked - name else ticked + name
                        else if (name == current) dismiss() else dismiss { onServer(name) }
                    }
                }
            } else when (val shown = listing) {
                Listing.Loading -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                }
                Listing.Offline -> item(span = { GridItemSpan(maxLineSpan) }) { OfflineNote() }
                Listing.Failed -> Unit
                is Listing.Files -> if (shown.files.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            stringResource(if (video) R.string.source_empty_videos else R.string.source_empty_images),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp)
                        )
                    }
                } else {
                    items(shown.files, key = { it.name }) { file ->
                        ServerFileTile(file, video, selected = file.name == current || file.name in ticked) {
                            if (onServerMultiple != null) ticked = if (file.name in ticked) ticked - file.name else ticked + file.name
                            else if (file.name == current) dismiss() else dismiss { onServer(file.name) }
                        }
                    }
                }
            }
        }
        // Where to look, in the thumb's reach
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (listing != Listing.Offline) {
                if (fromGallery) FindInGallery(pick, Modifier.fillMaxWidth())
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(true to R.string.nav_gallery, false to R.string.source_uploads).forEachIndexed { i, (gallery, label) ->
                        SegmentedButton(
                            selected = fromGallery == gallery,
                            onClick = { PickFrom.gallery = gallery },
                            shape = SegmentedButtonDefaults.itemShape(i, 2)
                        ) { Text(stringResource(label)) }
                    }
                }
            }
            if (onServerMultiple != null && ticked.isNotEmpty()) {
                Button(onClick = { dismiss { onServerMultiple(ticked) } }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.source_add_ticked, ticked.size))
                }
            }
        }
    }
}

/** Title, then the server (bold) with the count in parentheses, or offline after a dash in italics. */
@Composable
private fun SourceSheetHeader(video: Boolean, serverName: String?, isOffline: Boolean, count: Int?) {
    val countText = count?.let {
        pluralStringResource(if (video) R.plurals.source_count_videos else R.plurals.source_count_images, it, it)
    }
    val offline = stringResource(R.string.source_offline)
    Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp)) {
        Text(
            stringResource(if (video) R.string.source_sheet_title_video else R.string.source_sheet_title_image),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        if (serverName != null) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(serverName) }
                    when {
                        isOffline -> {
                            append(" – ")
                            withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(offline) }
                        }
                        countText != null -> append(" ($countText)")
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun DeviceTile(label: Int, icon: ImageVector, onClick: () -> Unit) {
    Column(
        Modifier
            .aspectRatio(1f)
            .clip(TileShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            textAlign = TextAlign.Center
        )
    }
}

/** A server file's thumbnail, loaded as the Gallery loads its tiles; a video with its length. */
@Composable
private fun ServerFileTile(file: ServerInputs.File, video: Boolean, selected: Boolean, onClick: () -> Unit) {
    val key = serverInputKey(file.name)
    val (bitmap, isLoading) = rememberLazyBitmap(cacheKey = key, isVideo = video, subfolder = file.subfolder, type = file.type)
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(TileShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .selectable(selected = selected, role = Role.Image, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        contentAlignment = Alignment.Center
    ) {
        when {
            image != null -> Image(image, contentDescription = file.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            !isLoading -> Icon(ImageVector.vectorResource(R.drawable.ic_broken_image), contentDescription = file.name, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (video && bitmap != null) {
            MediaCache.getVideoDurationMs(key)?.let { DurationBadge(it, Modifier.align(Alignment.BottomEnd).padding(6.dp)) }
        }
        if (selected) {
            Box(Modifier.matchParentSize().border(BorderStroke(3.dp, MaterialTheme.colorScheme.primary), TileShape))
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(ImageVector.vectorResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun OfflineNote() {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(ImageVector.vectorResource(R.drawable.ic_cloud_off), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.source_offline_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.source_offline_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

private val TileShape = RoundedCornerShape(12.dp)

/** The device picker's type for videos and GIFs: one type can't name both, so the two go as extra MIME types. */
private const val VIDEO_OR_GIF = "video/*|image/gif"

private fun android.content.Intent.videoOrGif(input: String): android.content.Intent = apply {
    if (input == VIDEO_OR_GIF) {
        type = "*/*"
        putExtra(android.content.Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "image/gif"))
    }
}

private class VideoOrGif : ActivityResultContracts.GetContent() {
    override fun createIntent(context: android.content.Context, input: String): android.content.Intent =
        super.createIntent(context, input).videoOrGif(input)
}

private class MultipleVideoOrGif : ActivityResultContracts.GetMultipleContents() {
    override fun createIntent(context: android.content.Context, input: String): android.content.Intent =
        super.createIntent(context, input).videoOrGif(input)
}

/** The phone's gallery picker, where each tap ticks one more, showing videos and GIFs only. */
private class GalleryVideosAndGifs : ActivityResultContracts.PickMultipleVisualMedia() {
    override fun createIntent(context: android.content.Context, input: PickVisualMediaRequest): android.content.Intent =
        super.createIntent(context, input).apply {
            type = "*/*"
            putExtra(android.content.Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "image/gif"))
        }
}
