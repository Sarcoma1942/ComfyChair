package sh.hnet.comfychair.ui.screens

import sh.hnet.comfychair.ui.components.cards.onPage
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.Closeness
import sh.hnet.comfychair.model.Telling
import sh.hnet.comfychair.ui.components.cards.TellingChoice
import sh.hnet.comfychair.ui.components.cards.tellingLabel
import sh.hnet.comfychair.model.EditStyle
import sh.hnet.comfychair.model.WatchLook
import sh.hnet.comfychair.model.WatchPlan
import sh.hnet.comfychair.navigation.MainRoute
import sh.hnet.comfychair.storage.WatchItem
import sh.hnet.comfychair.storage.WatchStatus
import sh.hnet.comfychair.ui.components.cards.CardChip
import sh.hnet.comfychair.ui.components.cards.CardSheet
import sh.hnet.comfychair.ui.components.cards.CardSheetFrame
import sh.hnet.comfychair.ui.components.cards.RowLook
import sh.hnet.comfychair.ui.components.cards.newCard
import sh.hnet.comfychair.ui.components.dialogs.ConfirmDialog
import sh.hnet.comfychair.ui.components.generation.SourceSheet
import sh.hnet.comfychair.ui.components.generation.rememberSourcePickerState
import sh.hnet.comfychair.ui.navigation.LocalTabReselects
import sh.hnet.comfychair.util.VideoFrames
import sh.hnet.comfychair.util.VideoWatcher

private const val REFRESH_MS = 5000L

private fun closenessLabel(closeness: Closeness): Int = when (closeness) {
    Closeness.QUICK -> R.string.watch_quick
    Closeness.CLOSE -> R.string.watch_close
    Closeness.EVERY -> R.string.watch_every
}

private fun closenessHint(closeness: Closeness): Int = when (closeness) {
    Closeness.QUICK -> R.string.watch_quick_hint
    Closeness.CLOSE -> R.string.watch_close_hint
    Closeness.EVERY -> R.string.watch_every_hint
}

@Composable
private fun statusText(item: WatchItem): String = when (item.status) {
    WatchStatus.WAITING -> stringResource(R.string.watch_status_waiting)
    WatchStatus.SENDING -> stringResource(R.string.watch_status_sending)
    WatchStatus.QUEUED -> stringResource(R.string.watch_status_queued)
    WatchStatus.WATCHING -> stringResource(R.string.watch_status_watching)
    WatchStatus.READY -> stringResource(R.string.watch_status_ready)
    WatchStatus.FAILED -> item.error ?: stringResource(R.string.watch_error_send)
}

/**
 * Videos and GIFs for the server's vision model to watch: a list that can be left to run (overnight, too), each with
 * how closely it's watched and the notes made of it, as cards to change and use.
 *
 * @param onUse Puts a video and its cards in Create, or in Edit in the given style
 */
@Composable
fun WatchScreen(onUse: (item: WatchItem, cards: List<Card>, edit: Boolean, style: EditStyle) -> Unit) {
    val context = LocalContext.current
    remember { VideoWatcher.ensureLoaded(context) }
    val items by VideoWatcher.items.collectAsState()
    val adding by VideoWatcher.adding.collectAsState()
    val setup by VideoWatcher.setup.collectAsState()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }

    var settingAll by rememberSaveable { mutableStateOf(false) }
    val looks by VideoWatcher.looks.collectAsState()

    // While the tab is shown, the server is asked how the jobs are getting on
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            VideoWatcher.checkSetup()
            while (true) {
                if (VideoWatcher.hasJobs()) VideoWatcher.refresh()
                delay(REFRESH_MS)
            }
        }
    }

    val picker = rememberSourcePickerState()
    SourceSheet(
        state = picker,
        video = true,
        current = null,
        allowGif = true,
        onDevice = { VideoWatcher.addFromDevice(listOf(it)) },
        onDeviceMultiple = { VideoWatcher.addFromDevice(it) },
        onServer = { VideoWatcher.addFromServer(it) },
        onServerMultiple = { names -> names.forEach(VideoWatcher::addFromServer) }
    )
    val list = rememberLazyListState()
    val reselects = LocalTabReselects.current
    LaunchedEffect(reselects) { reselects.collect { if (it == MainRoute.Watch) list.animateScrollToItem(0) } }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.watch_title), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.watch_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SetupNote(setup)
                    if (adding > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.watch_adding), modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            items(items.asReversed(), key = { it.id }) { item -> WatchRow(item, looks) { openId = item.id } }
            if (items.any { it.busy }) {
                item { Text(stringResource(R.string.watch_leave), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        // By the thumb
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
            if (items.size > 1) {
                OutlinedButton(onClick = { settingAll = true }, enabled = items.any { !it.busy }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.watch_all_open), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { picker.open() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.watch_add), modifier = Modifier.padding(start = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = { VideoWatcher.start() },
                    enabled = items.any { it.status == WatchStatus.WAITING || it.status == WatchStatus.FAILED },
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.watch_start_all), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }

    if (settingAll) WatchAllSheet(items) { settingAll = false }
    openId?.let { id ->
        val item = items.firstOrNull { it.id == id }
        if (item == null) {
            LaunchedEffect(id) { openId = null }
        } else {
            WatchSheet(item, onDismiss = { openId = null }, onUse = { cards, edit, style ->
                openId = null
                onUse(item, cards, edit, style)
            })
        }
    }
}

/** What the server still needs before it can watch. */
@Composable
private fun SetupNote(setup: VideoWatcher.Setup) {
    if (setup != VideoWatcher.Setup.OLD_COMFYUI && setup != VideoWatcher.Setup.NO_MODEL) return
    val links = LocalUriHandler.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.tertiaryContainer).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val ink = MaterialTheme.colorScheme.onTertiaryContainer
        if (setup == VideoWatcher.Setup.OLD_COMFYUI) {
            Text(stringResource(R.string.watch_needs_update), color = ink, style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(stringResource(R.string.watch_needs_model), color = ink, style = MaterialTheme.typography.bodyMedium)
            Text(WatchPlan.MODEL_FILE, color = ink, style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = { runCatching { links.openUri(WatchPlan.MODEL_URL) } }) { Text(stringResource(R.string.watch_model_link)) }
        }
    }
}

@Composable
private fun rememberClipFrame(item: WatchItem): ImageBitmap? {
    val context = LocalContext.current
    val frame by produceState<ImageBitmap?>(null, item.id) {
        value = withContext(Dispatchers.IO) {
            runCatching { VideoFrames.firstFrame(context, Uri.fromFile(VideoWatcher.file(item)), 256)?.asImageBitmap() }.getOrNull()
        }
    }
    return frame
}

@Composable
private fun WatchRow(item: WatchItem, looks: List<WatchLook>, onOpen: () -> Unit) {
    val frame = rememberClipFrame(item)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onOpen)
            .padding(8.dp)
    ) {
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            if (frame != null) Image(frame, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Rounded.Movie, contentDescription = null)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                statusText(item),
                style = MaterialTheme.typography.bodyMedium,
                color = when (item.status) {
                    WatchStatus.FAILED -> MaterialTheme.colorScheme.error
                    WatchStatus.READY -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                (listOf(stringResource(closenessLabel(item.closeness)), stringResource(tellingLabel(item.telling))) + looks.filter { it.id in item.focus }.map { it.name }).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (item.busy) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(24.dp), strokeWidth = 2.dp)
    }
}

/** A video of the list: its notes, to change and use, and how to watch it (again). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun WatchSheet(item: WatchItem, onDismiss: () -> Unit, onUse: (cards: List<Card>, edit: Boolean, style: EditStyle) -> Unit) {
    // The newest notes first; back to them when another watch is done
    var version by remember(item.notes.size) { mutableIntStateOf(item.notes.lastIndex) }
    var editing by remember { mutableStateOf<Pair<Card, Boolean>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val notes = item.notes.getOrNull(version)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)
        ) {
            Text(item.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(statusText(item), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (notes != null) {
                if (item.notes.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        item.notes.forEachIndexed { i, n ->
                            FilterChip(selected = i == version, onClick = { version = i }, label = {
                                Text(stringResource(R.string.watch_version, i + 1, stringResource(closenessLabel(n.closeness))))
                            })
                        }
                    }
                }
                Text(
                    stringResource(R.string.watch_notes_hint, DateUtils.getRelativeTimeSpanString(notes.time).toString()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val people = notes.cards.filter { it.isPerson }
                RowLook.entries.forEach { look ->
                    val cards = notes.cards.filter { it.row == look.row }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(look.icon, contentDescription = null, tint = look.onPage(), modifier = Modifier.size(18.dp))
                            Text(stringResource(look.label), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = 6.dp))
                            if (look != RowLook.WHO) TextButton(onClick = { editing = newCard(look.row).copy(seen = true) to true }) { Text(stringResource(R.string.card_new)) }
                        }
                        cards.forEach { card ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { editing = card to false }.padding(vertical = 2.dp)
                            ) {
                                CardChip(card, emptyList(), doers = if (people.size > 1) people.filter { it.id in card.by } else emptyList())
                                Text(
                                    card.plainText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(start = 8.dp)
                                )
                            }
                        }
                    }
                }
                Button(onClick = { onUse(notes.cards, false, EditStyle.CHANGE) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.watch_use_create)) }
                FilledTonalButton(onClick = { onUse(notes.cards, true, EditStyle.SMOOTH) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.watch_use_smooth)) }
                HorizontalDivider()
            }

            Text(stringResource(R.string.watch_how), style = MaterialTheme.typography.titleMedium)
            HowToWatch(item.closeness, item.telling, item.focus, enabled = !item.busy) { closeness, telling, focus -> VideoWatcher.setUp(item.id, closeness, telling, focus) }
            if (item.busy) {
                FilledTonalButton(onClick = { VideoWatcher.stop(item.id) }, enabled = item.status != WatchStatus.SENDING, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.watch_stop))
                }
            } else {
                Button(onClick = { VideoWatcher.start(listOf(item.id)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (item.notes.isEmpty()) R.string.watch_now else R.string.watch_again))
                }
                Text(stringResource(R.string.watch_later_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.watch_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }

    editing?.let { (card, new) ->
        val cards = notes?.cards.orEmpty()
        CardSheet(
            card, stringResource(if (new) R.string.card_new else R.string.card_change),
            onDismiss = { editing = null },
            onSave = { edited ->
                editing = null
                VideoWatcher.saveNotes(item.id, version, if (new) cards + edited else cards.map { if (it.id == edited.id) edited else it })
            },
            onDelete = if (new) null else ({
                editing = null
                VideoWatcher.saveNotes(item.id, version, cards.filterNot { it.id == card.id })
            }),
            doers = cards.filter { it.isPerson },
            chosenDoers = cards.filter { it.isPerson && it.id in card.by },
            chosenTargets = cards.filter { it.isPerson && it.id in card.to }
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.watch_delete_title, item.name),
            text = stringResource(R.string.watch_delete_text),
            confirmLabel = stringResource(R.string.watch_delete),
            onConfirm = {
                confirmDelete = false
                VideoWatcher.remove(item.id)
            },
            onDismiss = { confirmDelete = false },
            destructive = true
        )
    }
}

/** One thing to look at hardest: tapped to tick it, held to change it (a [FilterChip] can't be held). */
@Composable
private fun LookChip(name: String, on: Boolean, enabled: Boolean, onClick: () -> Unit, icon: ImageVector? = if (on) Icons.Rounded.Check else null, onHold: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .border(1.dp, if (on) Color.Transparent else MaterialTheme.colorScheme.outline, shape)
            .combinedClickable(
                enabled = enabled,
                role = if (onHold == null) Role.Button else Role.Checkbox,
                onLongClickLabel = stringResource(R.string.watch_look_change),
                onLongClick = onHold,
                onClick = onClick
            )
            .semantics { if (onHold != null) selected = on }
            .heightIn(min = 44.dp)
            .padding(horizontal = 14.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 6.dp).size(18.dp))
        Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The name of something to look at hardest, and what the model is told to look for. */
@Composable
private fun LookSheet(look: WatchLook, new: Boolean, onDismiss: () -> Unit, onSave: (WatchLook) -> Unit, onDelete: () -> Unit) {
    var name by remember(look.id) { mutableStateOf(look.name) }
    var words by remember(look.id) { mutableStateOf(look.words) }
    CardSheetFrame(stringResource(if (new) R.string.watch_look_new else R.string.watch_look_change), onDismiss) {
        OutlinedTextField(
            value = name, onValueChange = { name = it }, singleLine = true,
            label = { Text(stringResource(R.string.watch_look_name)) },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = words, onValueChange = { words = it }, minLines = 2,
            label = { Text(stringResource(R.string.photo_button_look)) },
            supportingText = { Text(stringResource(R.string.watch_look_words_hint)) },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { onSave(look.copy(name = name.trim(), words = words.trim())) },
            enabled = name.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.card_save)) }
        if (!new) TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.card_remove), color = MaterialTheme.colorScheme.error)
        }
    }
}

/** How closely to watch, and what to look at hardest: for one video or for the whole list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HowToWatch(closeness: Closeness, telling: Telling, focus: Set<String>, enabled: Boolean, onChange: (Closeness, Telling, Set<String>) -> Unit) {
    val looks by VideoWatcher.looks.collectAsState()
    var changingLook by remember { mutableStateOf<Pair<WatchLook, Boolean>?>(null) }
    Closeness.entries.forEach { choice ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .selectable(selected = closeness == choice, enabled = enabled, role = Role.RadioButton) { onChange(choice, telling, focus) }
                .padding(4.dp)
        ) {
            RadioButton(selected = closeness == choice, onClick = null, enabled = enabled)
            Column(Modifier.padding(start = 8.dp)) {
                Text(stringResource(closenessLabel(choice)) + " · " + stringResource(R.string.watch_looks, choice.looksPerSecond), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(closenessHint(choice)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    TellingChoice(telling, enabled = enabled) { onChange(closeness, it, focus) }
    Text(stringResource(R.string.watch_look_hardest), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(R.string.watch_look_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        looks.forEach { look ->
            val on = look.id in focus
            LookChip(
                look.name, on, enabled = enabled,
                onClick = { onChange(closeness, telling, if (on) focus - look.id else focus + look.id) },
                onHold = { changingLook = look to false }
            )
        }
        LookChip(
            stringResource(R.string.watch_look_new), on = false, enabled = enabled, icon = Icons.Rounded.Add,
            onClick = { changingLook = WatchLook(UUID.randomUUID().toString(), "", "") to true }
        )
    }
    changingLook?.let { (look, new) ->
        LookSheet(
            look, new,
            onDismiss = { changingLook = null },
            onSave = {
                changingLook = null
                VideoWatcher.saveLook(it)
                // Made here, so it's wanted here
                if (new) onChange(closeness, telling, focus + it.id)
            },
            onDelete = {
                changingLook = null
                VideoWatcher.removeLook(look.id)
            }
        )
    }
}

/** How the whole list is to be watched, starting from what most of it is set to now. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WatchAllSheet(items: List<WatchItem>, onDismiss: () -> Unit) {
    val free = items.filterNot { it.busy }
    val usual = remember { free.groupingBy { Triple(it.closeness, it.telling, it.focus) }.eachCount().maxByOrNull { it.value }?.key }
    var closeness by remember { mutableStateOf(usual?.first ?: Closeness.CLOSE) }
    var focus by remember { mutableStateOf(usual?.third.orEmpty()) }
    var telling by remember { mutableStateOf(usual?.second ?: Telling.FULL) }
    var again by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)
        ) {
            Text(stringResource(R.string.watch_all_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.watch_all_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HowToWatch(closeness, telling, focus, enabled = true) { c, t, f ->
                closeness = c
                telling = t
                focus = f
            }
            if (free.any { it.status == WatchStatus.READY }) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(again, role = Role.Checkbox) { again = it }.padding(vertical = 10.dp, horizontal = 4.dp)
                ) {
                    Checkbox(checked = again, onCheckedChange = null)
                    Text(stringResource(R.string.watch_all_again), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
                }
            }
            Button(
                onClick = {
                    VideoWatcher.setUpAll(closeness, telling, focus, again)
                    onDismiss()
                },
                enabled = free.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.watch_all_use, free.size)) }
        }
    }
}
