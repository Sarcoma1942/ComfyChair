package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.CardRow
import sh.hnet.comfychair.model.PhotoButton
import sh.hnet.comfychair.model.Polish
import sh.hnet.comfychair.model.Telling
import sh.hnet.comfychair.ui.components.generation.SourceSheet
import sh.hnet.comfychair.ui.components.generation.rememberPhoto
import sh.hnet.comfychair.ui.components.generation.rememberSourcePickerState
import sh.hnet.comfychair.util.PhotoReader
import sh.hnet.comfychair.util.TextWriter

private const val REFRESH_MS = 3000L

/** Brings back the cards being made of pictures and the words being written, for as long as it's shown. */
@Composable
fun KeepPhotosRead() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(lifecycle) {
        PhotoReader.ensureLoaded(context)
        TextWriter.ensureLoaded(context)
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                if (PhotoReader.hasJobs()) PhotoReader.refresh()
                if (TextWriter.hasJobs()) TextWriter.refresh()
                delay(REFRESH_MS)
            }
        }
    }
}

@Composable
private fun Picture(name: String, size: Dp, modifier: Modifier = Modifier) {
    val photo = rememberPhoto(remember(name) { PhotoReader.file(name) }, 256)
    Box(modifier.size(size).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        if (photo != null) Image(photo, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
    }
}

/**
 * Makes cards out of pictures: a picture held and dropped on a button (or tapped, then the button tapped) is described
 * by the server's vision model, only as far as the button says, and becomes a card of the library.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun PhotoButtons() {
    val context = LocalContext.current
    remember { PhotoReader.ensureLoaded(context) }
    KeepPhotosRead()
    val buttons by PhotoReader.buttons.collectAsState()
    val pictures by PhotoReader.pictures.collectAsState()
    val jobs by PhotoReader.jobs.collectAsState()
    val drag = remember { BoardDrag() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    // The picture a tapped button takes from: the newest until another is tapped
    var chosen by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pictures) { if (chosen !in pictures) chosen = pictures.firstOrNull() }
    LaunchedEffect(pictures.firstOrNull()) { chosen = pictures.firstOrNull() }
    // The button being changed, and whether it's new
    var editing by remember { mutableStateOf<Pair<PhotoButton, Boolean>?>(null) }

    val picker = rememberSourcePickerState()
    // The button a picture is being picked for; null: just put beside them
    var pickingFor by remember { mutableStateOf<PhotoButton?>(null) }
    SourceSheet(
        state = picker,
        video = false,
        current = null,
        onDevice = { PhotoReader.addFromDevice(listOf(it), pickingFor) },
        onDeviceMultiple = { PhotoReader.addFromDevice(it, pickingFor) },
        onServer = { PhotoReader.addFromServer(it, pickingFor) }
    )

    fun drop() {
        val picture = drag.held?.picture ?: return
        buttons.firstOrNull { it.id == drag.over }?.let { PhotoReader.read(picture, it) }
    }

    Box(Modifier.fillMaxWidth().zIndex(1f).onGloballyPositioned { origin = it.positionInWindow() }) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .onGloballyPositioned { drag.board = it.boundsInWindow() }
                .padding(12.dp)
        ) {
            Text(stringResource(R.string.photo_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.photo_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .clickable {
                            pickingFor = null
                            picker.open()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = stringResource(R.string.photo_add), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                pictures.forEach { name ->
                    key(name) {
                        Box {
                            Picture(
                                name, 72.dp,
                                Modifier
                                    .alpha(if (drag.held?.picture == name) 0.3f else 1f)
                                    .border(3.dp, if (chosen == name) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(10.dp))
                                    .clickable { chosen = name }
                                    .dragSource(drag, Held(picture = name), onDrop = ::drop)
                            )
                            // Small, so most of the picture is left to hold
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(5.dp).size(24.dp).clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.55f)).clickable { PhotoReader.removePicture(name) },
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.photo_remove), tint = Color.White, modifier = Modifier.size(16.dp)) }
                        }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                buttons.forEach { button ->
                    key(button.id) {
                        val look = RowLook.of(CardRow.of(button.section))
                        val over = drag.over == button.id
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .dropTarget(drag, button.id)
                                .clip(RoundedCornerShape(14.dp))
                                .background(look.tone)
                                .border(3.dp, if (over) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(14.dp))
                                .combinedClickable(
                                    onLongClickLabel = stringResource(R.string.photo_button_change),
                                    onLongClick = { editing = button to false }
                                ) {
                                    val picture = chosen
                                    if (picture != null) PhotoReader.read(picture, button) else {
                                        pickingFor = button
                                        picker.open()
                                    }
                                }
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 14.dp)
                        ) {
                            Icon(look.icon, contentDescription = null, tint = look.color, modifier = Modifier.size(20.dp))
                            Text(button.name, color = look.ink, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                        .clickable { editing = PhotoButton(UUID.randomUUID().toString(), "", "", "People") to true }
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 12.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.photo_button_new), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp))
                }
            }
            jobs.forEach { job ->
                key(job.id) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Picture(job.picture, 40.dp)
                        Text(
                            job.error ?: stringResource(R.string.photo_reading, job.button.name),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (job.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
                        )
                        if (job.error == null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else TextButton(onClick = { PhotoReader.read(job.picture, job.button) }) { Text(stringResource(R.string.photo_retry)) }
                        IconButton(onClick = { PhotoReader.dismiss(job.id) }) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.photo_stop)) }
                    }
                }
            }
        }
        // The picture held, under the finger
        drag.held?.picture?.let { name ->
            val lift = with(LocalDensity.current) { 44.dp.toPx() }
            Picture(name, 64.dp, Modifier.offset { (drag.position - origin).let { IntOffset((it.x - lift).roundToInt(), (it.y - lift).roundToInt()) } })
        }
    }

    editing?.let { (button, new) ->
        PhotoButtonSheet(button, new, onDismiss = { editing = null }, onSave = {
            editing = null
            PhotoReader.saveButton(it)
        }, onDelete = {
            editing = null
            PhotoReader.removeButton(button.id)
        })
    }
}

/**
 * A photo button's name, what it looks for in a picture, and where its cards go.
 *
 * @param clip It's a button for videos
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhotoButtonSheet(button: PhotoButton, new: Boolean, clip: Boolean = false, onDismiss: () -> Unit, onSave: (PhotoButton) -> Unit, onDelete: () -> Unit) {
    var name by remember(button.id) { mutableStateOf(button.name) }
    var look by remember(button.id) { mutableStateOf(button.look) }
    var section by remember(button.id) { mutableStateOf(button.section) }
    var telling by remember(button.id) { mutableStateOf(button.telling) }
    CardSheetFrame(stringResource(if (new) R.string.photo_button_new else R.string.photo_button_change), onDismiss) {
        OutlinedTextField(
            value = name, onValueChange = { name = it }, singleLine = true,
            label = { Text(stringResource(R.string.photo_button_name)) },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = look, onValueChange = { look = it }, minLines = 2,
            label = { Text(stringResource(R.string.photo_button_look)) },
            supportingText = { Text(stringResource(if (clip) R.string.watch_look_words_hint else R.string.photo_button_look_hint)) },
            modifier = Modifier.fillMaxWidth()
        )
        PolishWords(
            "${if (clip) "video" else "photo"}:${button.id}", Polish.LOOK, name, look, onWords = { look = it }, label = R.string.photo_button_polish,
            question = { Polish.lookQuestion(section, name, it, clip) }, onName = { if (name.isBlank()) name = it }
        )
        TellingChoice(telling, enabled = true, said = Telling.saidIn(look), closeUp = true) { telling = it }
        Text(stringResource(R.string.photo_button_section), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PhotoButton.SECTIONS.forEach { choice ->
                FilterChip(selected = section == choice, onClick = { section = choice }, label = { Text(stringResource(if (choice == "People") R.string.photo_section_person else sectionLabel(choice))) })
            }
        }
        Button(
            onClick = { onSave(button.copy(name = name.trim(), look = look.trim(), section = section, telling = telling)) },
            enabled = name.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.card_save)) }
        if (!new) TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.card_remove), color = MaterialTheme.colorScheme.error)
        }
    }
}
