package sh.hnet.comfychair.ui.components.generation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.cache.GalleryThumbnails
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.cache.Thumb
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.CardFilter
import sh.hnet.comfychair.model.GallerySort
import sh.hnet.comfychair.repository.GalleryRepository
import sh.hnet.comfychair.storage.GalleryTags
import sh.hnet.comfychair.ui.components.SortMenu
import sh.hnet.comfychair.ui.components.cards.FindByCardsSheet
import sh.hnet.comfychair.ui.components.cards.findByCardsLabel
import sh.hnet.comfychair.ui.components.formatPlaybackTime
import sh.hnet.comfychair.ui.components.shared.SelectableFrame
import sh.hnet.comfychair.ui.components.shared.SelectionState
import sh.hnet.comfychair.ui.components.shared.TileMark
import sh.hnet.comfychair.ui.components.sortLabel
import sh.hnet.comfychair.viewmodel.GalleryItem

/** How files are looked for where one is added, the same everywhere until the app is closed: several often go together. */
internal object PickFrom {
    /** From the Gallery, or from what was uploaded to the server */
    var gallery by mutableStateOf(true)
    var cards by mutableStateOf(CardFilter())
    var sort by mutableStateOf(GallerySort.NEWEST)
}

/**
 * The Gallery's pictures or videos to pick from.
 *
 * @param items Those made with the cards looked for, in the order chosen
 * @param sorted How many of all [total] have cards to go by
 */
internal class GalleryPick(
    val items: List<GalleryItem> = emptyList(),
    val total: Int = 0,
    val sorted: Int = 0,
    val choices: CardFilter.Choices = CardFilter.Choices(emptyMap(), emptyList(), emptyMap()),
    val loading: Boolean = true
)

@Composable
internal fun rememberGalleryPick(video: Boolean): GalleryPick {
    val context = LocalContext.current
    val repository = remember { GalleryRepository.getInstance().also { it.initialize(context) } }
    val all by repository.galleryItems.collectAsState()
    val made by GalleryTags.made.collectAsState()
    val loading by repository.isLoading.collectAsState()
    val refreshing by repository.isRefreshing.collectAsState()
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { ConnectionManager.currentServerId?.let { GalleryTags.ensureLoaded(context, it) } }
        if (repository.galleryItems.value.isEmpty()) repository.refresh()
    }
    val filter = PickFrom.cards
    val busy = loading || refreshing
    val sort = PickFrom.sort
    val found by produceState(GalleryPick(), all, made, filter, sort, video, busy) {
        value = withContext(Dispatchers.Default) {
            val items = sort.of(all.filter { it.isVideo == video })
            val cards = items.map { made[it.promptId]?.of(it.filename) }
            GalleryPick(
                if (filter.isEmpty) items else items.filterIndexed { i, _ -> filter.matches(cards[i]) },
                items.size, cards.count { it != null }, filter.choices(cards.filterNotNull()), busy && items.isEmpty()
            )
        }
    }
    return found
}

/** "Find by cards" for a sheet that picks from the Gallery; narrowed down, it says to what, with a button to end that. The order is beside it. */
@Composable
internal fun FindInGallery(pick: GalleryPick, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val filter = PickFrom.cards
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        FilledTonalButton(onClick = { open = true }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.Style, contentDescription = null)
            Text(findByCardsLabel(filter, pick.choices), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
        }
        if (!filter.isEmpty) IconButton(onClick = { PickFrom.cards = CardFilter() }) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.find_cards_all))
        }
        Box {
            var sorting by remember { mutableStateOf(false) }
            IconButton(onClick = { sorting = true }) {
                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = stringResource(R.string.sort_by, sortLabel(PickFrom.sort)))
            }
            SortMenu(sorting, PickFrom.sort, onPick = { PickFrom.sort = it }, onDismiss = { sorting = false })
        }
    }
    if (open) {
        val unread by GalleryTags.unread.collectAsState()
        FindByCardsSheet(
            filter = filter, choices = pick.choices, found = pick.items.size, sorted = pick.sorted, total = pick.total, unread = unread,
            onChange = { PickFrom.cards = it }, onDismiss = { open = false }
        )
    }
}

/** As high as the files in a sheet get, so the first of them aren't out of the thumb's reach. */
@Composable
internal fun pickerHeight(): Dp = LocalWindowInfo.current.containerDpSize.height * 0.55f

/** A picture or video of the Gallery, a video with its length; [ticking] several, each has a circle for its tick. */
@Composable
internal fun GalleryTile(item: GalleryItem, selected: Boolean, ticking: Boolean, onChange: (Boolean) -> Unit) {
    val key = item.toCacheKey()
    val thumb by produceState(GalleryThumbnails.peekAny(key), key.keyString) {
        value = GalleryThumbnails.load(GalleryThumbnails.Source(key, item.isVideo, item.subfolder, item.type), TILE_PX)
    }
    val bitmap = (thumb as? Thumb.Image)?.bitmap
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    val description = stringResource(if (item.isVideo) R.string.content_description_gallery_video_thumbnail else R.string.content_description_gallery_thumbnail)
    SelectableFrame(
        selecting = ticking || selected,
        state = if (selected) SelectionState.SELECTED else SelectionState.NONE,
        corner = 12.dp,
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = selected, role = if (ticking) Role.Checkbox else Role.Image, onValueChange = onChange)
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
            if (item.isVideo && bitmap != null) MediaCache.getVideoDurationMs(key)?.let { length ->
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
