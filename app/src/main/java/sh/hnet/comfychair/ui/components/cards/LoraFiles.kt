package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.model.Loras
import sh.hnet.comfychair.storage.LoraDetails
import sh.hnet.comfychair.ui.components.dialogs.FullScreenDialogBars

/**
 * The server's LoRAs in the folders they're in, to tick some and press OK. It opens in the folder that was last picked
 * from for [wanted]. What's used often is at the bottom, by the thumb.
 *
 * @param chosen Ticked at first
 * @param one Only one can be picked
 */
@Composable
fun LoraFiles(shelf: LoraShelf, wanted: LoraFor, chosen: List<String>, one: Boolean, onDismiss: () -> Unit, onPick: (List<String>) -> Unit) {
    var path by remember { mutableStateOf(LoraDetails.folder(wanted).takeIf { was -> shelf.names.any { Loras.isIn(it, was) } }.orEmpty()) }
    var ticked by remember { mutableStateOf(chosen) }
    var find by remember { mutableStateOf("") }
    val wish = find.trim()
    val inside = remember(shelf, path) { Loras.folder(shelf.names, path) }
    val folders = if (wish.isEmpty()) inside.folders else emptyList()
    // Looks through the folder that's open and those in it
    val files = if (wish.isEmpty()) inside.files else shelf.names.filter {
        Loras.isIn(it, path) && (it.contains(wish, ignoreCase = true) || Loras.label(it).contains(wish, ignoreCase = true) || shelf.note(it).contains(wish, ignoreCase = true))
    }
    // In sight, in the folders in sight too
    val here = folders.flatMap { it.names } + files
    val list = rememberLazyListState()
    LaunchedEffect(path, wish) { list.scrollToItem(0) }

    fun up() {
        path = path.substringBeforeLast('/', "")
        find = ""
    }
    fun tick(names: List<String>) {
        ticked = if (ticked.containsAll(names)) ticked - names.toSet() else ticked + names.filter { it !in ticked }
    }
    Dialog(
        // Back goes up a folder first
        onDismissRequest = { if (find.isNotEmpty()) find = "" else if (path.isNotEmpty()) up() else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        FullScreenDialogBars()
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Text(stringResource(if (one) R.string.lora_files_one else R.string.lora_files), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    if (here.isEmpty()) Text(
                        stringResource(if (shelf.names.isEmpty()) R.string.lora_none else R.string.lora_files_none),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp)
                    )
                    LazyColumn(state = list, modifier = Modifier.fillMaxWidth()) {
                        items(folders, key = { "folder/" + it.path }) { folder ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable { path = folder.path }.heightIn(min = 60.dp).padding(start = 16.dp, end = 8.dp)
                            ) {
                                Icon(Icons.Rounded.Folder, contentDescription = null, tint = LoraLook.onPage())
                                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                                    Text(folder.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val picked = folder.names.count { it in ticked }
                                    Text(
                                        pluralStringResource(R.plurals.lora_files_in, folder.names.size, folder.names.size) + if (picked > 0) " · " + stringResource(R.string.lora_files_picked, picked) else "",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!one) {
                                    val whole = stringResource(R.string.lora_files_whole, folder.name)
                                    TriStateCheckbox(
                                        if (ticked.containsAll(folder.names)) ToggleableState.On else if (folder.names.any { it in ticked }) ToggleableState.Indeterminate else ToggleableState.Off,
                                        onClick = { tick(folder.names) }, modifier = Modifier.semantics { contentDescription = whole }
                                    )
                                }
                            }
                        }
                        items(files, key = { it }) { name ->
                            val on = name in ticked
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().then(
                                    if (one) Modifier.selectable(on, role = Role.RadioButton) { ticked = listOf(name) }
                                    else Modifier.toggleable(on, role = Role.Checkbox) { tick(listOf(name)) }
                                ).heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp)
                            ) {
                                Icon(LoraLook.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 6.dp)) {
                                    Text(Loras.label(name), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val note = shelf.note(name).lineSequence().firstOrNull { it.isNotBlank() }?.trim()
                                    // Where it was found, or what's known of it
                                    val below = listOfNotNull(Loras.folderOf(name).takeIf { wish.isNotEmpty() && it.isNotEmpty() }, note).joinToString(" · ")
                                    if (below.isNotEmpty()) Text(below, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (one) RadioButton(on, onClick = null, modifier = Modifier.padding(12.dp)) else Checkbox(on, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                            }
                        }
                    }
                }
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = ::up, enabled = path.isNotEmpty()) { Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.lora_files_up)) }
                        val scroll = rememberScrollState()
                        LaunchedEffect(path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).horizontalScroll(scroll)) {
                            Step(stringResource(R.string.lora_title), last = path.isEmpty()) { path = "" }
                            val steps = path.split('/').filter { it.isNotEmpty() }
                            steps.forEachIndexed { i, step ->
                                Text("/", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Step(step, last = i == steps.lastIndex) { path = steps.take(i + 1).joinToString("/") }
                            }
                        }
                        if (!one && here.isNotEmpty()) TextButton(onClick = { tick(here) }) {
                            Text(stringResource(if (ticked.containsAll(here)) R.string.lora_files_no_more else R.string.lora_files_all))
                        }
                    }
                    OutlinedTextField(
                        find, { find = it }, placeholder = { Text(stringResource(R.string.lora_find)) }, singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
                        trailingIcon = if (find.isEmpty()) null else ({
                            IconButton(onClick = { find = "" }) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.button_clear_search)) }
                        }),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(52.dp)) { Text(stringResource(R.string.button_cancel)) }
                        Button(onClick = {
                            LoraDetails.setFolder(wanted, path)
                            onPick(ticked)
                        }, modifier = Modifier.weight(1f).height(52.dp)) {
                            Text(if (one || ticked.isEmpty()) stringResource(R.string.lora_files_ok) else stringResource(R.string.lora_files_ok_count, ticked.size))
                        }
                    }
                }
            }
        }
    }
}

/** A folder of the path that's open; a tap goes back to it. */
@Composable
private fun Step(name: String, last: Boolean, onOpen: () -> Unit) = Text(
    name, style = MaterialTheme.typography.titleSmall, maxLines = 1,
    color = if (last) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
    modifier = Modifier.clickable(enabled = !last, onClick = onOpen).padding(horizontal = 6.dp, vertical = 12.dp)
)
