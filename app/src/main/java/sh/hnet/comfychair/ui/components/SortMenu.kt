package sh.hnet.comfychair.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.GallerySort

@Composable
fun sortLabel(sort: GallerySort): String = stringResource(
    when (sort) {
        GallerySort.NEWEST -> R.string.sort_newest
        GallerySort.OLDEST -> R.string.sort_oldest
        GallerySort.NAME -> R.string.sort_name
    }
)

/** The orders the Gallery's files can be in, the [current] one ticked. */
@Composable
fun SortMenu(expanded: Boolean, current: GallerySort, onPick: (GallerySort) -> Unit, onDismiss: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        GallerySort.entries.forEach { sort ->
            DropdownMenuItem(
                text = { Text(sortLabel(sort)) },
                trailingIcon = if (sort == current) ({ Icon(Icons.Rounded.Check, contentDescription = null) }) else null,
                onClick = {
                    onDismiss()
                    onPick(sort)
                }
            )
        }
    }
}
