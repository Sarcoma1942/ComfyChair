package sh.hnet.comfychair.ui.components.generation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import sh.hnet.comfychair.R
import sh.hnet.comfychair.viewmodel.GalleryItem

/**
 * Videos to put into a film: the phone's own first ([onPhone] opens its picker), then the Gallery's, sorted and
 * narrowed down by cards if need be, any number of them ticked and added in the order they were ticked.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ClipPickerSheet(onDismiss: () -> Unit, onPhone: () -> Unit, onAdd: (List<GalleryItem>) -> Unit) {
    val pick = rememberGalleryPick(video = true)
    val grid = rememberLazyGridState()
    LaunchedEffect(PickFrom.cards, PickFrom.sort) { grid.scrollToItem(0) }
    var ticked by remember { mutableStateOf<List<GalleryItem>>(emptyList()) }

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
            state = grid,
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f, fill = false).heightIn(max = pickerHeight())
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
            if (pick.items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    if (pick.loading) LoadingIndicator()
                    else Text(
                        stringResource(if (PickFrom.cards.isEmpty) R.string.films_no_videos else R.string.find_cards_none),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
            items(pick.items, key = { "${it.promptId}_${it.filename}" }) { item ->
                val key = item.toCacheKey()
                GalleryTile(item, selected = ticked.any { it.toCacheKey() == key }, ticking = true) { on ->
                    ticked = if (on) ticked + item else ticked.filterNot { it.toCacheKey() == key }
                }
            }
        }
        FindInGallery(pick, Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp))
        Button(
            onClick = { dismiss { onAdd(ticked) } },
            enabled = ticked.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)
        ) { Text(stringResource(R.string.source_add_ticked, ticked.size)) }
    }
}
