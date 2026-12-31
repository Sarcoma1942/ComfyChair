package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.model.Loras
import sh.hnet.comfychair.storage.LoraDetails
import sh.hnet.comfychair.storage.LoraNotes
import sh.hnet.comfychair.ui.components.LoraStrengthControl
import sh.hnet.comfychair.ui.components.StackButton
import sh.hnet.comfychair.util.LoraStrengthMath

/** How LoRAs look beside the rows of cards. */
object LoraLook {
    /** The colours of one model's LoRAs: of its icon, of the chip and of what's written on that. */
    class Tones(val color: Color, val tone: Color, val ink: Color)

    private val TONES = listOf(
        Tones(Color(0xFFFFB878), Color(0xFF6D3A00), Color(0xFFFFDCBF)), // orange
        Tones(Color(0xFFD0BCFF), Color(0xFF4F378B), Color(0xFFEADDFF)), // violet
        Tones(Color(0xFFFFB0CB), Color(0xFF8C1D4B), Color(0xFFFFD9E3)), // pink
        Tones(Color(0xFF80D5CB), Color(0xFF00504A), Color(0xFFA0F2E7)), // teal
        Tones(Color(0xFFA9C7FF), Color(0xFF1F4A86), Color(0xFFD6E3FF)), // blue
        Tones(Color(0xFFFFB4AB), Color(0xFF8A1C17), Color(0xFFFFDAD6)), // red
        Tones(Color(0xFFEAC44A), Color(0xFF5A4400), Color(0xFFFFE08D)), // gold
        Tones(Color(0xFF9BD67D), Color(0xFF24511A), Color(0xFFC3F3A8)), // green
        Tones(Color(0xFF8AD0EE), Color(0xFF004D63), Color(0xFFBCE9FF)), // cyan
    )
    private val FIXED = listOf("MiniMax H3", "SDXL", "Pony", "Illustrious", "Wan", "Flux", "Qwen", "LTX", "Krea")
    private val UNKNOWN = Tones(Color(0xFFC6C6CC), Color(0xFF46474D), Color(0xFFE3E2E9))

    /** A model's own colours, the same wherever it turns up; grey for what isn't known. */
    fun of(model: String): Tones = when {
        model.isEmpty() -> UNKNOWN
        model in FIXED -> TONES[FIXED.indexOf(model)]
        else -> TONES[2 + model.lowercase().hashCode().mod(TONES.size - 2)]
    }

    val icon = Icons.Rounded.Extension
    val color = Color(0xFFCBE266)
    val tone = Color(0xFF465200)
    val ink = Color(0xFFECF7B4)

    /** On the page itself: too pale for a light one, where the tone stands out. */
    @Composable
    fun onPage(): Color = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) tone else color
}

/** The server's LoRAs, those for [wanted] first, with what's known of them; it's looked up where nothing says what they're for. */
class LoraShelf(val names: List<String>, val suiting: List<String>, val notes: Map<String, String>, val loading: Boolean) {
    /** The server has said what it has, and [name] isn't there */
    fun lacks(name: String): Boolean = Loras.find(LoraSelection(name), names) == null

    fun note(name: String): String = notes[LoraNotes.key(name)].orEmpty()

    /** Whether [name] is one that's looked for with [wish]: by its name, its folder, its note or its tags. */
    fun isFound(name: String, wish: String): Boolean =
        wish.isEmpty() || listOf(name, Loras.label(name), note(name), LoraDetails.of(name).tags).any { it.contains(wish, ignoreCase = true) }
}

@Composable
fun rememberLoras(wanted: LoraFor): LoraShelf {
    val context = LocalContext.current
    remember { LoraDetails.ensureLoaded(context) }
    val models by ConnectionManager.modelCache.collectAsState()
    val details by LoraDetails.all.collectAsState()
    val notes = LoraNotes.remember()
    LaunchedEffect(models.loras) { LoraDetails.look(models.loras) }
    return remember(models, details, notes, wanted) {
        fun madeFor(name: String) = LoraDetails.madeFor(name, details)
        val sorted = Loras.sorted(models.loras, wanted, ::madeFor)
        LoraShelf(sorted, sorted.filter { Loras.suits(madeFor(it), wanted) }, notes, models.isLoading)
    }
}

/** [name] as it's put on a board: at the strength it was last used. */
fun loraToUse(name: String): LoraSelection = LoraSelection(name, LoraDetails.of(name).strength)

internal fun strengthText(strength: Float): String = LoraStrengthMath.format(strength.toDouble())

/**
 * A LoRA as a chip: its name, with its [strength] where it's in use, else the start of its [note].
 *
 * @param missing The server doesn't have it, so it's left out
 * @param shared It's set for everything, in Options
 * @param tones Its model's colours, where there are LoRAs for different ones
 */
@Composable
fun LoraChip(
    name: String, modifier: Modifier = Modifier, strength: Float? = null, note: String = "", missing: Boolean = false, shared: Boolean = false, tones: LoraLook.Tones? = null, onRemove: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(12.dp)
    val ink = if (missing) MaterialTheme.colorScheme.onErrorContainer else if (shared) MaterialTheme.colorScheme.onSurface else tones?.ink ?: LoraLook.ink
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .background(if (missing) MaterialTheme.colorScheme.errorContainer else if (shared) Color.Transparent else tones?.tone ?: LoraLook.tone)
            .border(1.dp, if (shared) LoraLook.onPage() else Color.Transparent, shape)
            .heightIn(min = 40.dp)
            .padding(start = 10.dp)
    ) {
        Icon(LoraLook.icon, contentDescription = null, tint = if (missing || shared) ink else tones?.color ?: LoraLook.color, modifier = Modifier.size(18.dp))
        Column(Modifier.padding(start = 6.dp, end = 4.dp, top = 2.dp, bottom = 2.dp).widthIn(max = 170.dp)) {
            Text(
                Loras.label(name), style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textDecoration = if (missing) TextDecoration.LineThrough else null
            )
            val below = if (missing) stringResource(R.string.lora_missing) else if (shared) stringResource(R.string.lora_from_options) else note.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            if (below.isNotEmpty()) Text(below, style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (strength != null) Text(strengthText(strength), style = MaterialTheme.typography.labelMedium, color = ink, modifier = Modifier.padding(horizontal = 4.dp))
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.board_remove, Loras.label(name)), tint = ink, modifier = Modifier.size(16.dp))
            }
        } else {
            Box(Modifier.size(8.dp))
        }
    }
}

/** The board's row of LoRAs: its own, after those [shared] by everything. */
@Composable
fun LoraRow(
    own: List<LoraSelection>, shared: List<LoraSelection>, shelf: LoraShelf, drag: BoardDrag?, selected: Boolean,
    onSelect: () -> Unit, onOpen: (LoraSelection) -> Unit, onRemove: (String) -> Unit, onDrop: () -> Unit = {}
) {
    val lit = drag != null && drag.overBoard && drag.held?.lora != null
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (lit) LoraLook.tone else MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(if (selected) 1.dp else 0.dp, if (selected) LoraLook.onPage() else Color.Transparent, shape)
            .clickable(onClick = onSelect)
            .heightIn(min = 42.dp)
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(56.dp).clip(RoundedCornerShape(8.dp)).background(LoraLook.tone).padding(vertical = 1.dp)
        ) {
            Icon(LoraLook.icon, contentDescription = null, tint = LoraLook.color, modifier = Modifier.size(18.dp))
            FitText(stringResource(R.string.label_lora), MaterialTheme.typography.labelSmall, LoraLook.ink)
        }
        if (own.isEmpty() && shared.isEmpty()) Text(
            stringResource(R.string.lora_row_hint), style = MaterialTheme.typography.bodyMedium,
            color = if (lit) LoraLook.ink else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp)
        )
        else FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f).padding(start = 6.dp)
        ) {
            shared.forEach { lora ->
                key("shared/" + lora.name) {
                    LoraChip(lora.name, Modifier.clip(shape).clickable { onOpen(lora) }, lora.strength, missing = shelf.lacks(lora.name), shared = true)
                }
            }
            own.forEach { lora ->
                key(lora.name) {
                    val held = Held(lora = lora, added = true)
                    val chip = Modifier.alpha(if (drag != null && drag.held?.id == held.id) 0.3f else 1f).clip(shape).clickable { onOpen(lora) }
                    LoraChip(
                        lora.name, if (drag == null) chip else chip.dragSource(drag, held, onHold = { onOpen(lora) }, onDrop = onDrop),
                        lora.strength, missing = shelf.lacks(lora.name), onRemove = { onRemove(lora.name) }
                    )
                }
            }
        }
    }
}

/** The tray's LoRAs, to drag up or tap; holding one opens it. */
@Composable
fun LoraTray(shelf: LoraShelf, used: List<LoraSelection>, drag: BoardDrag, onDrop: () -> Unit, onPlace: (String) -> Unit, onOpen: (String) -> Unit, onAll: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(64.dp)) {
        if (shelf.names.isEmpty()) {
            Text(stringResource(R.string.lora_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
            LookAgain(shelf.loading)
            return@Row
        }
        StackButton(Icons.Rounded.Search, stringResource(R.string.gallery_filter_all), onAll, Modifier.heightIn(min = 42.dp).widthIn(min = 48.dp))
        if (shelf.suiting.isEmpty()) Text(
            stringResource(R.string.lora_none_suit), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
        )
        else LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            items(shelf.suiting, key = { it }) { name ->
                val there = Loras.has(used, name)
                LoraChip(
                    name, note = shelf.note(name),
                    modifier = Modifier.alpha(if (there) 0.5f else 1f).clip(shape)
                        .clickable { if (there) onOpen(name) else onPlace(name) }
                        .dragSource(drag, Held(lora = loraToUse(name)), upwards = true, onHold = { onOpen(name) }, onDrop = onDrop)
                )
            }
        }
    }
}

@Composable
internal fun LookAgain(loading: Boolean) {
    OutlinedButton(onClick = { ConnectionManager.refreshServerData() }, enabled = !loading) {
        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.lora_look_again), modifier = Modifier.padding(start = 6.dp))
    }
}

/**
 * All about one LoRA: its note, the words it listens for, what it's made for, and how strong it is where it's in use.
 * It's saved however the sheet is closed.
 *
 * @param strength Null where it isn't in use
 * @param shared It's set for everything, in Options: another strength counts here only
 */
@Composable
fun LoraSheet(
    name: String, onDismiss: () -> Unit, strength: Float? = null, shared: Boolean = false, missing: Boolean = false,
    onStrength: (Float) -> Unit = {}, onAdd: (() -> Unit)? = null, onRemove: (() -> Unit)? = null
) {
    val context = LocalContext.current
    remember { LoraDetails.ensureLoaded(context) }
    val focus = LocalFocusManager.current
    val known by LoraDetails.all.collectAsState()
    val before = LoraNotes.remember()[LoraNotes.key(name)].orEmpty()
    var note by remember(name) { mutableStateOf(before) }
    var words by remember(name) { mutableStateOf(LoraDetails.of(name).words) }
    var tags by remember(name) { mutableStateOf(LoraDetails.of(name).tags) }
    var strong by remember(name) { mutableFloatStateOf(strength ?: LoraSelection.DEFAULT_STRENGTH) }

    /** What's typed is only taken in once the field is left */
    fun save(alsoStrength: Boolean = true) {
        focus.clearFocus(force = true)
        if (note.trim() != before) LoraNotes.set(context, name, note)
        LoraDetails.change(name) { it.copy(words = words.trim(), tags = tags.trim()) }
        if (alsoStrength && strength != null && strong != strength) {
            LoraDetails.change(name) { it.copy(strength = strong) }
            onStrength(strong)
        }
    }
    fun leave() {
        save()
        onDismiss()
    }
    CardSheetFrame(Loras.label(name), ::leave) {
        val file = name.replace('\\', '/')
        Text(file, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (missing) Text(stringResource(R.string.lora_missing_about), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        if (shared) Text(stringResource(R.string.lora_shared_about), style = MaterialTheme.typography.bodyMedium)
        if (strength != null) LoraStrengthControl("sheet:$name", strong, { strong = it })
        OutlinedTextField(
            note, { note = it }, label = { Text(stringResource(R.string.lora_notes)) }, placeholder = { Text(stringResource(R.string.lora_notes_hint)) },
            minLines = 2, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            tags, { tags = it }, label = { Text(stringResource(R.string.lora_tags)) }, placeholder = { Text(stringResource(R.string.lora_tags_hint)) },
            supportingText = { Text(stringResource(R.string.lora_tags_about)) }, modifier = Modifier.fillMaxWidth()
        )
        // Those other LoRAs have already, to put on with a tap
        val own = Loras.tags(tags).map { it.lowercase() }
        val others = remember(known) { Loras.tagsInUse(known.values.map { it.tags }) }.filter { it.lowercase() !in own }.take(MOST_TAGS)
        if (others.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            others.forEach { tag ->
                key(tag) {
                    val label = stringResource(R.string.lora_tag_add, tag)
                    AssistChip(onClick = { tags = (Loras.tags(tags) + tag).joinToString(", ") }, label = { Text(tag) }, modifier = Modifier.semantics { contentDescription = label })
                }
            }
        }
        OutlinedTextField(
            words, { words = it }, label = { Text(stringResource(R.string.lora_words)) },
            supportingText = { Text(stringResource(R.string.lora_words_about)) }, modifier = Modifier.fillMaxWidth()
        )
        Text(stringResource(R.string.lora_made_for), style = MaterialTheme.typography.titleSmall)
        val made = LoraDetails.madeFor(name, known)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(LoraFor.H3 to R.string.lora_for_h3, LoraFor.PICTURES to R.string.lora_for_pictures, LoraFor.OTHER to R.string.lora_for_other, LoraFor.UNCLEAR to R.string.lora_for_unclear).forEach { (choice, label) ->
                FilterChip(selected = made == choice, onClick = { LoraDetails.change(name) { it.copy(chosen = choice) } }, label = { Text(stringResource(label)) })
            }
        }
        if (onAdd != null) Button(
            onClick = {
                save()
                onDismiss()
                onAdd()
            }, modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.button_add_lora)) }
        else Button(onClick = ::leave, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.button_done)) }
        if (onRemove != null) TextButton(
            onClick = {
                save(alsoStrength = false)
                onDismiss()
                onRemove()
            }, modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.button_remove_lora), color = MaterialTheme.colorScheme.error) }
    }
}

/**
 * All the server's LoRAs: to find one, see their notes, and choose which are used.
 *
 * @param chosen Those in use; null where they're only looked through
 */
@Composable
fun LoraPicker(chosen: List<LoraSelection>?, wanted: LoraFor, onDismiss: () -> Unit, onChange: (List<LoraSelection>) -> Unit = {}) {
    val shelf = rememberLoras(wanted)
    var find by remember { mutableStateOf("") }
    // Nothing to leave out where they're looked through
    var every by remember { mutableStateOf(chosen == null) }
    var opened by remember { mutableStateOf<String?>(null) }
    val used = chosen.orEmpty()
    val open = opened
    if (open != null) {
        val lora = used.firstOrNull { Loras.key(it.name) == Loras.key(open) }
        LoraSheet(
            open, onDismiss = { opened = null }, strength = lora?.strength, missing = shelf.lacks(open),
            onStrength = { new -> onChange(Loras.put(used, LoraSelection(open, new))) },
            onAdd = if (chosen == null || lora != null || used.size >= LoraSelection.MAX_CHAIN_LENGTH) null else ({ onChange(Loras.put(used, loraToUse(open))) }),
            onRemove = if (lora == null) null else ({ onChange(Loras.remove(used, open)) })
        )
        return
    }
    CardSheetFrame(stringResource(R.string.lora_title), onDismiss) {
        if (chosen != null) {
            Text(
                stringResource(if (used.size >= LoraSelection.MAX_CHAIN_LENGTH) R.string.lora_full else R.string.lora_pick_hint, LoraSelection.MAX_CHAIN_LENGTH),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (used.isNotEmpty()) {
                Text(stringResource(R.string.lora_in_use), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    used.forEach { lora ->
                        key(lora.name) {
                            LoraChip(
                                lora.name, Modifier.clip(RoundedCornerShape(12.dp)).clickable { opened = lora.name }, lora.strength, missing = shelf.lacks(lora.name),
                                onRemove = { onChange(Loras.remove(used, lora.name)) }
                            )
                        }
                    }
                }
            }
        }
        if (shelf.names.isEmpty()) Text(stringResource(R.string.lora_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            OutlinedTextField(
                find, { find = it }, label = { Text(stringResource(R.string.lora_find)) }, leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            if (chosen != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !every, onClick = { every = false }, label = { Text(stringResource(R.string.lora_that_suit)) })
                FilterChip(selected = every, onClick = { every = true }, label = { Text(stringResource(R.string.gallery_filter_all)) })
            }
        }
        val wish = find.trim()
        val found = (if (every) shelf.names else shelf.suiting).filter { shelf.isFound(it, wish) }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.heightIn(min = 240.dp)) {
            found.take(MOST_SHOWN).forEach { name ->
                key(name) {
                    LoraLine(name, shelf.note(name), inUse = Loras.has(used, name), onNote = { opened = name }) {
                        when {
                            chosen == null -> opened = name
                            Loras.has(used, name) -> onChange(Loras.remove(used, name))
                            used.size < LoraSelection.MAX_CHAIN_LENGTH -> onChange(Loras.put(used, loraToUse(name)))
                        }
                    }
                }
            }
            if (found.size > MOST_SHOWN) Text(stringResource(R.string.lora_more, found.size - MOST_SHOWN), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LookAgain(shelf.loading)
    }
}

/** More tags than these aren't offered on the sheet of one LoRA */
private const val MOST_TAGS = 16

/** More than anybody looks through at once; the rest is found by name */
private const val MOST_SHOWN = 80

/** One LoRA of the list: a tap uses it or puts it back, and its note has a button of its own. */
@Composable
private fun LoraLine(name: String, note: String, inUse: Boolean, onNote: () -> Unit, onTap: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(shape).background(if (inUse) LoraLook.tone else MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClick = onTap).heightIn(min = 52.dp).padding(start = 12.dp)
    ) {
        val ink = if (inUse) LoraLook.ink else MaterialTheme.colorScheme.onSurface
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(Loras.label(name), style = MaterialTheme.typography.titleSmall, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (note.isNotBlank()) Text(note.trim(), style = MaterialTheme.typography.bodySmall, color = if (inUse) ink else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onNote) { Icon(Icons.Rounded.EditNote, contentDescription = stringResource(R.string.title_lora_note, Loras.label(name)), tint = ink) }
    }
}

/** A few LoRAs in use and the way to change them, for a screen without a board. */
@Composable
fun LoraButton(chosen: List<LoraSelection>, wanted: LoraFor, modifier: Modifier = Modifier, onChange: (List<LoraSelection>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    FilledTonalButton(onClick = { open = true }, modifier = modifier) {
        Icon(LoraLook.icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(
            when (chosen.size) {
                0 -> stringResource(R.string.label_lora)
                1 -> Loras.label(chosen[0].name) + " " + strengthText(chosen[0].strength)
                else -> stringResource(R.string.lora_count, chosen.size)
            },
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp)
        )
    }
    if (open) LoraPicker(chosen, wanted, onDismiss = { open = false }, onChange = onChange)
}
