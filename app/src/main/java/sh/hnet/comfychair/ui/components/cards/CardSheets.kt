package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.CardRow
import sh.hnet.comfychair.model.Periods
import sh.hnet.comfychair.model.Polish
import sh.hnet.comfychair.storage.CardLibrary
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.ui.components.generation.SexChoice
import sh.hnet.comfychair.ui.components.generation.rememberPhoto

/** A new, empty card for [row]; something people do or wear is said of whoever it's given to. */
fun newCard(row: CardRow): Card =
    Card(CardLibrary.newId(), row.mainSection, "", if (row == CardRow.WEAR || row == CardRow.WHAT) "${Card.SUBJECT} " else "")

/** A new, empty card with [look]: a whole style, or a time. */
fun newCard(look: OwnLook): Card = newCard(look.row).copy(section = look.section)

/** A copy of [card] for a board. */
fun Card.forBoard(): Card = copy(id = CardLibrary.newId())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardSheetFrame(title: String, onDismiss: () -> Unit, footer: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = if (footer == null) 24.dp else 8.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                content()
            }
            // Always in sight, however long the rest is
            if (footer != null) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)) { footer() }
        }
    }
}

/**
 * A card's name and words, to change them.
 *
 * @param doers The people who can do it (the board's); empty in the library
 * @param onDelete Takes it off the board or out of the library; null for a new card
 * @param onKeep Puts a copy in the library; null where it's already from there
 */
@Composable
fun CardSheet(
    card: Card,
    title: String,
    onDismiss: () -> Unit,
    onSave: (Card) -> Unit,
    onDelete: (() -> Unit)? = null,
    onKeep: ((Card) -> Unit)? = null,
    doers: List<Card> = emptyList(),
    chosenDoers: List<Card> = emptyList(),
    chosenTargets: List<Card> = emptyList(),
    /** Something about what picking people does */
    peopleHint: String? = null,
    people: List<PeopleStorage.Person> = emptyList()
) {
    var name by remember(card.id) { mutableStateOf(card.name) }
    var words by remember(card.id) { mutableStateOf(card.plainText.trim()) }
    var section by remember(card.id) { mutableStateOf(card.section) }
    var sex by remember(card.id) { mutableStateOf(card.sex) }
    var by by remember(card.id) { mutableStateOf(chosenDoers.map { it.id }) }
    var aimed by remember(card.id) { mutableStateOf(card.aimed) }
    // Empty while it's left to the app
    var to by remember(card.id) { mutableStateOf(if (card.to.isEmpty()) emptyList() else chosenTargets.map { it.id }) }
    val now = card.copy(section = section)
    fun edited(): Card {
        val given = name.trim().ifEmpty { Card.nameFor(words) }
        if (card.isPerson) return card.copy(name = given, text = words.trim(), sex = sex)
        // Only a choice made here is kept: otherwise it stays with the first person, whoever that is
        val chosen = if (by == chosenDoers.map { it.id }) card.by else by
        return card.copy(section = section).withPlainText(words).copy(name = given, by = chosen).let {
            if (it.canAim && aimed) it.copy(aimed = true, to = to) else it.copy(aimed = false, to = emptyList())
        }
    }
    CardSheetFrame(title, onDismiss) {
        CardPicture(card, 120.dp, Modifier.clip(RoundedCornerShape(12.dp)))
        if (!card.isPerson && card.row.sections.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                card.row.sections.forEach { choice ->
                    FilterChip(selected = section == choice, onClick = { section = choice }, label = { Text(stringResource(sectionLabel(choice))) })
                }
            }
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            singleLine = true,
            label = { Text(stringResource(R.string.card_name)) },
            modifier = Modifier.fillMaxWidth()
        )
        if (card.isPerson) SexChoice(sex, onChange = { sex = it })
        OutlinedTextField(
            value = words,
            onValueChange = { words = it },
            minLines = 2,
            label = {
                Text(stringResource(when {
                    card.isPerson -> R.string.card_words_person
                    section == "People" -> R.string.card_words_wear
                    section == "Actions" -> if (aimed) R.string.card_words_do_to else R.string.card_words_do
                    section == "Dialogue" -> R.string.card_words_say
                    section == Periods.SECTION -> R.string.card_words_period
                    else -> R.string.card_words
                }))
            },
            modifier = Modifier.fillMaxWidth()
        )
        PolishWords(
            card.id, if (card.isPerson) Polish.PERSON else section, name, words, onWords = { words = it }, aimed = aimed && now.canAim,
            onName = { if (name.isBlank() && !card.isPerson) name = it }
        )
        if (now.hasDoers && doers.isNotEmpty()) {
            Text(stringResource(R.string.card_who_does_it), style = MaterialTheme.typography.titleSmall)
            PeopleChips(doers, people, by) { person ->
                by = if (person.id in by) by - person.id else by + person.id
                to = to - person.id
            }
        }
        if (now.canAim) {
            val others = doers.filter { it.id !in by }
            // On a board it's somebody of it; a new card can leave it open
            val open = others.isEmpty() || peopleHint != null
            val shown = if (!aimed) emptyList() else if (open) to else to.ifEmpty { chosenTargets.map { it.id }.filter { it !in by } }.ifEmpty { others.take(1).map { it.id } }
            Text(stringResource(R.string.card_who_to), style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                FilterChip(selected = !aimed, onClick = { aimed = false; to = emptyList() }, label = { Text(stringResource(R.string.card_to_nobody)) })
                if (open) FilterChip(selected = aimed && to.isEmpty(), onClick = { aimed = true; to = emptyList() }, label = { Text(stringResource(R.string.card_to_someone)) })
                others.forEach { person ->
                    CardChip(
                        person, people, highlighted = person.id in shown,
                        modifier = Modifier.alpha(if (person.id in shown) 1f else NOT_CHOSEN).clickable {
                            // One the app chose gives way to the user's own choice
                            to = if (person.id !in shown) to + person.id else shown - person.id
                            aimed = to.isNotEmpty()
                        }
                    )
                }
            }
            if (aimed && !now.isSpeech) {
                Text(stringResource(R.string.card_to_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (peopleHint != null && now.hasDoers && doers.isNotEmpty()) {
            Text(peopleHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(
            onClick = { onSave(edited()) },
            enabled = words.isNotBlank() || (card.isPerson && name.isNotBlank()),
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.card_save)) }
        if (onKeep != null && !card.isPerson) {
            FilledTonalButton(onClick = { onKeep(edited()) }, enabled = words.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.card_keep))
            }
        }
        if (onDelete != null) {
            TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.card_remove), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** How much of someone who isn't chosen is seen: the border alone is easily missed. */
private const val NOT_CHOSEN = 0.45f

/** The people of a board to choose from. */
@Composable
private fun PeopleChips(all: List<Card>, people: List<PeopleStorage.Person>, chosen: List<String>, onToggle: (Card) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        all.forEach { person -> CardChip(person, people, highlighted = person.id in chosen, modifier = Modifier.alpha(if (person.id in chosen) 1f else NOT_CHOSEN).clickable { onToggle(person) }) }
    }
}

/** Someone of the People library on a board: which of their photos go along, and the way to change them for good. */
@Composable
fun BoardPersonSheet(
    card: Card,
    person: PeopleStorage.Person,
    /** The photos going along now */
    used: List<String>,
    onDismiss: () -> Unit,
    /** The photos chosen, and the card with what they have on */
    onSave: (List<String>, Card) -> Unit,
    onEditPerson: () -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val storage = remember { PeopleStorage(context) }
    var chosen by remember(card.id) { mutableStateOf(used) }
    var outfit by remember(card.id) { mutableStateOf(card.outfit) }
    var hair by remember(card.id) { mutableStateOf(card.hair) }
    CardSheetFrame(card.name, onDismiss) {
        if (person.photos.isEmpty()) {
            Text(stringResource(R.string.msg_person_no_photos))
        } else {
            Text(stringResource(R.string.board_person_photos), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                person.photos.forEach { photo ->
                    val bitmap = rememberPhoto(storage.photoFile(person, photo), 256)
                    val selected = photo in chosen
                    Box(
                        Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .border(if (selected) 3.dp else 0.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp))
                            // One stays: without any, the first ones would be used again
                            .clickable { chosen = if (!selected) chosen + photo else if (chosen.size > 1) chosen - photo else chosen },
                        contentAlignment = Alignment.Center
                    ) {
                        if (bitmap != null) Image(bitmap, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
        if (person.wardrobe.outfits.isNotEmpty()) WornChoice(stringResource(R.string.wardrobe_outfits), person.wardrobe.outfits, outfit) { outfit = it }
        if (person.wardrobe.hair.isNotEmpty()) WornChoice(stringResource(R.string.wardrobe_hair), person.wardrobe.hair, hair) { hair = it }
        if (person.photos.isNotEmpty() || person.wardrobe.outfits.isNotEmpty() || person.wardrobe.hair.isNotEmpty()) {
            Button(
                onClick = { onSave(if (chosen != used) person.photos.filter { it in chosen } else card.photos, card.copy(outfit = outfit, hair = hair)) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.card_save)) }
        }
        FilledTonalButton(onClick = onEditPerson, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.people_edit, card.name)) }
        TextButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.card_remove), color = MaterialTheme.colorScheme.error)
        }
    }
}

/** The words MiniMax's guide wants at least for a new scene. */
private const val H3_WORDS = 350

/**
 * What the cards come to, as H3 will be told; and the ways to change it by hand.
 *
 * @param words How many words H3 has to picture the scene from, to say when that's few; null where it doesn't matter
 * @param details Has it filled in, where that can be
 * @param onEdit Starts the user's own version from this one
 * @param onGoOn Goes back to the version they made before; null without one
 * @param isFull It was written out in full from the cards
 * @param onWriteMyself The empty prompt screen, without the cards and what's on them
 */
@Composable
fun PromptSheet(prompt: String, isFull: Boolean, words: Int?, onDismiss: () -> Unit, details: (@Composable () -> Unit)?, onEdit: () -> Unit, onGoOn: (() -> Unit)?, onWriteMyself: () -> Unit) {
    CardSheetFrame(stringResource(R.string.board_prompt_title), onDismiss) {
        if (isFull) Text(stringResource(R.string.full_shown), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        SelectionContainer {
            Text(prompt.ifEmpty { stringResource(R.string.board_prompt_empty) }, style = MaterialTheme.typography.bodyMedium)
        }
        if (words != null && words in 1 until H3_WORDS) {
            Text(
                pluralStringResource(R.plurals.board_words, words, words),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        details?.invoke()
        if (onGoOn != null) {
            Button(onClick = onGoOn, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.board_own_go_on)) }
            FilledTonalButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.board_own_replace)) }
        } else {
            Button(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.board_own_edit)) }
        }
        TextButton(onClick = onWriteMyself, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.board_write_myself)) }
    }
}
