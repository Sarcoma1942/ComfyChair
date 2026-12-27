package sh.hnet.comfychair.ui.components.generation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import sh.hnet.comfychair.R
import sh.hnet.comfychair.cache.GalleryThumbnails
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.cache.Thumb
import sh.hnet.comfychair.repository.GalleryRepository
import sh.hnet.comfychair.ui.components.formatPlaybackTime
import sh.hnet.comfychair.ui.components.shared.SelectableFrame
import sh.hnet.comfychair.ui.components.shared.SelectionState
import sh.hnet.comfychair.ui.components.shared.TileMark
import sh.hnet.comfychair.viewmodel.GalleryItem

/**
 * Videos to put into a film: the phone's own first ([onPhone] opens its picker), then the Gallery's, newest first, any
 * number of them ticked and added in the order they were ticked.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ClipPickerSheet(onDismiss: () -> Unit, onPhone: () -> Unit, onAdd: (List<GalleryItem>) -> Unit) {
    val context = LocalContext.current
    val repository = remember { GalleryRepository.getInstance().also { it.initialize(context) } }
    val all by repository.galleryItems.collectAsState()
    val loading by repository.isLoading.collectAsState()
    val refreshing by repository.isRefreshing.collectAsState()
    val videos = remember(all) { all.filter { it.isVideo } }
    var ticked by remember { mutableStateOf<List<GalleryItem>>(emptyList()) }
    LaunchedEffect(Unit) { if (videos.isEmpty()) repository.refresh() }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun dismiss(then: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            onDismiss()
            then()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f, fill = false)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.films_add_clips),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)
                )
            }
            item {
                DeviceTile(R.string.source_from_device, ImageVector.vectorResource(R.drawable.ic_photo_library)) { dismiss(onPhone) }
            }
            if (videos.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    if (loading || refreshing) LoadingIndicator()
                    else Text(
                        stringResource(R.string.films_no_videos),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
            items(videos, key = { "${it.promptId}_${it.filename}" }) { item ->
                val key = item.toCacheKey()
                VideoTile(item, selected = ticked.any { it.toCacheKey() == key }) { on ->
                    ticked = if (on) ticked + item else ticked.filterNot { it.toCacheKey() == key }
                }
            }
        }
        Button(
            onClick = { dismiss { onAdd(ticked) } },
            enabled = ticked.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)
        ) { Text(stringResource(R.string.source_add_ticked, ticked.size)) }
    }
}

/** A video of the Gallery, with its length, to be ticked. */
@Composable
private fun VideoTile(item: GalleryItem, selected: Boolean, onChange: (Boolean) -> Unit) {
    val key = item.toCacheKey()
    val thumb by produceState(GalleryThumbnails.peekAny(key), key.keyString) {
        value = GalleryThumbnails.load(GalleryThumbnails.Source(key, item.isVideo, item.subfolder, item.type), TILE_PX)
    }
    val bitmap = (thumb as? Thumb.Image)?.bitmap
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    val description = stringResource(R.string.content_description_gallery_video_thumbnail)
    SelectableFrame(
        selecting = true,
        state = if (selected) SelectionState.SELECTED else SelectionState.NONE,
        corner = 12.dp,
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = onChange)
            .semantics { contentDescription = description }
    ) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            when {
                image != null -> Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                thumb != null -> Icon(
                    ImageVector.vectorResource(R.drawable.ic_broken_image), contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (bitmap != null) MediaCache.getVideoDurationMs(key)?.let { length ->
                TileMark(Modifier.align(Alignment.BottomEnd)) {
                    Text(
                        formatPlaybackTime(length, roundUp = true),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

/** Thumbnails are read at about a third of a phone's width. */
private const val TILE_PX = 384
