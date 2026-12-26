package sh.hnet.comfychair.ui.components.cards

import android.media.MediaPlayer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.Wardrobe
import sh.hnet.comfychair.storage.CardLibrary
import sh.hnet.comfychair.storage.PeopleStorage

/** A person's outfits, hairstyles and voice: what they have on when they're put on a board, and how they sound there. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WardrobeEditor(person: PeopleStorage.Person, storage: PeopleStorage, onChanged: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val wardrobe = person.wardrobe
    fun change(edit: (Wardrobe) -> Wardrobe) {
        storage.changeWardrobe(person.id, edit)
        onChanged()
    }
    // A card being changed or added, and whether it's hair; and the choice of where a new one comes from
    var open by remember { mutableStateOf<Pair<Card, Boolean>?>(null) }
    var adding by remember { mutableStateOf<Boolean?>(null) }
    var voiceOpen by remember { mutableStateOf(false) }
    val unreadable = stringResource(R.string.error_reference_unreadable)
    val pickRecording = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val kept = withContext(Dispatchers.IO) { storage.setRecording(context, person.id, uri) }
            if (!kept) Toast.makeText(context, unreadable, Toast.LENGTH_SHORT).show()
            onChanged()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier) {
        listOf(false, true).forEach { hair ->
            val cards = if (hair) wardrobe.hair else wardrobe.outfits
            val on = if (hair) wardrobe.hairNow else wardrobe.wearing
            Text(stringResource(if (hair) R.string.wardrobe_hair else R.string.wardrobe_outfits), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                if (cards.isNotEmpty()) {
                    FilterChip(
                        selected = on == null || cards.none { it.id == on },
                        onClick = { change { if (hair) it.copy(hairNow = null) else it.copy(wearing = null) } },
                        label = { Text(stringResource(R.string.wardrobe_as_photos)) }
                    )
                }
                cards.forEach { card ->
                    CardChip(
                        card, emptyList(), highlighted = card.id == on,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).combinedClickable(
                            onLongClick = { open = card to hair },
                            onClick = { change { if (hair) it.copy(hairNow = card.id) else it.copy(wearing = card.id) } }
                        )
                    )
                }
                AssistChip(
                    onClick = { adding = hair },
                    label = { Text(stringResource(if (hair) R.string.wardrobe_add_hair else R.string.wardrobe_add_outfit)) },
                    leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
            }
        }
        if (wardrobe.outfits.isNotEmpty() || wardrobe.hair.isNotEmpty()) {
            Text(stringResource(R.string.wardrobe_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(stringResource(R.string.wardrobe_voice), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            AssistChip(onClick = { voiceOpen = true }, label = { Text(wardrobe.voice.ifEmpty { stringResource(R.string.wardrobe_voice_describe) }) })
            val recording = storage.recordingFile(person)
            if (recording == null) {
                AssistChip(
                    onClick = { pickRecording.launch("audio/*") },
                    label = { Text(stringResource(R.string.wardrobe_recording_add)) },
                    leadingIcon = { Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlayButton(recording)
                    Text(stringResource(R.string.wardrobe_recording), style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = {
                        storage.setRecording(context, person.id, null)
                        onChanged()
                    }) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.wardrobe_recording_remove), modifier = Modifier.size(18.dp)) }
                }
            }
        }
        Text(stringResource(R.string.wardrobe_voice_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    adding?.let { hair ->
        FromLibrary(
            hair,
            onDismiss = { adding = null },
            onNew = {
                adding = null
                open = Card(CardLibrary.newId(), "People", "", "${Card.SUBJECT} ") to hair
            },
            onAdd = { card ->
                adding = null
                change { it.with(card.copy(id = CardLibrary.newId()), hair) }
            }
        )
    }
    open?.let { (card, hair) ->
        val isNew = (wardrobe.outfits + wardrobe.hair).none { it.id == card.id }
        CardSheet(
            card, stringResource(if (hair) R.string.wardrobe_hair else R.string.wardrobe_outfits),
            onDismiss = { open = null },
            onSave = { edited ->
                open = null
                change { it.with(edited, hair) }
            },
            onDelete = if (isNew) null else ({
                open = null
                change { it.without(card.id) }
            })
        )
    }
    if (voiceOpen) {
        var words by remember { mutableStateOf(wardrobe.voice) }
        CardSheetFrame(stringResource(R.string.wardrobe_voice), onDismiss = { voiceOpen = false }) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Wardrobe.VOICES.forEach { voice -> FilterChip(selected = words == voice, onClick = { words = voice }, label = { Text(voice) }) }
            }
            OutlinedTextField(
                value = words, onValueChange = { words = it }, minLines = 2,
                label = { Text(stringResource(R.string.wardrobe_voice_words)) }, modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = {
                voiceOpen = false
                change { it.copy(voice = words.trim()) }
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.card_save)) }
        }
    }
}

/** Where a new outfit or hairstyle comes from: one of the library's cards (photo buttons make those), or written now. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FromLibrary(hair: Boolean, onDismiss: () -> Unit, onNew: () -> Unit, onAdd: (Card) -> Unit) {
    val context = LocalContext.current
    remember { CardLibrary.ensureLoaded(context) }
    val library by CardLibrary.cards.collectAsState()
    val cards = library.filter { !it.isPerson && it.section == "People" && it.isHair == hair }
    CardSheetFrame(stringResource(if (hair) R.string.wardrobe_add_hair else R.string.wardrobe_add_outfit), onDismiss) {
        Text(
            stringResource(if (cards.isEmpty()) R.string.wardrobe_no_cards else R.string.wardrobe_from_cards),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            cards.forEach { card -> CardChip(card, emptyList(), modifier = Modifier.clip(RoundedCornerShape(12.dp)).combinedClickable { onAdd(card) }) }
        }
        FilledTonalButton(onClick = onNew, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wardrobe_write_new)) }
    }
}

/** Plays a recording, and stops it. */
@Composable
private fun PlayButton(file: File) {
    var player by remember(file) { mutableStateOf<MediaPlayer?>(null) }
    fun stop() {
        player?.release()
        player = null
    }
    DisposableEffect(file) { onDispose { stop() } }
    IconButton(onClick = {
        if (player != null) stop() else player = try {
            MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener { stop() }
                prepare()
                start()
            }
        } catch (_: Exception) {
            null
        }
    }) {
        Icon(
            if (player == null) Icons.Rounded.PlayArrow else Icons.Rounded.Stop,
            contentDescription = stringResource(if (player == null) R.string.wardrobe_recording_play else R.string.wardrobe_recording_stop)
        )
    }
}

/** What someone has on for one board, out of their [cards]; null: as in their photos. */
@Composable
fun WornChoice(title: String, cards: List<Card>, chosen: String?, onChoose: (String?) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.horizontalScroll(rememberScrollState())) {
        FilterChip(selected = cards.none { it.id == chosen }, onClick = { onChoose(null) }, label = { Text(stringResource(R.string.wardrobe_as_photos)) })
        cards.forEach { card ->
            CardChip(card, emptyList(), highlighted = card.id == chosen, modifier = Modifier.clip(RoundedCornerShape(12.dp)).combinedClickable { onChoose(card.id) })
        }
    }
}
