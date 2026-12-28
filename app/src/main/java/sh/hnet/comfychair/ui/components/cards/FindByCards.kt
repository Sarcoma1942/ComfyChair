package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.CardFilter
import sh.hnet.comfychair.model.CardKind
import sh.hnet.comfychair.model.CardRow
import sh.hnet.comfychair.model.Sex
import sh.hnet.comfychair.storage.PeopleStorage

@Composable
private fun sexLabel(sex: Sex) = stringResource(if (sex == Sex.MALE) R.string.sex_male else R.string.sex_female)

/** What a button that opens [FindByCardsSheet] says: what's looked for, once something is. */
@Composable
fun findByCardsLabel(filter: CardFilter, choices: CardFilter.Choices): String =
    if (filter.isEmpty) stringResource(R.string.find_cards)
    else (filter.sexes.map { sexLabel(it) } + choices.people.filter { it.first.id in filter.people }.map { it.first.name } + filter.cards.map { it.second })
        .joinToString(", ").ifEmpty { stringResource(R.string.find_cards) }

/** Opens [FindByCardsSheet]; while the Gallery is narrowed down it says to what, with a button beside it to end that. */
@Composable
fun FindByCardsButton(filter: CardFilter, choices: CardFilter.Choices, onOpen: () -> Unit, onClear: () -> Unit) {
    val label = findByCardsLabel(filter, choices)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ExtendedFloatingActionButton(
            onClick = onOpen,
            // The button keeps its text from screen readers, so the icon says it
            icon = { Icon(Icons.Rounded.Style, contentDescription = label) },
            text = {
                Text(
                    label,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 110.dp)
                )
            }
        )
        if (!filter.isEmpty) {
            SmallFloatingActionButton(onClick = onClear) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.find_cards_all)) }
        }
    }
}

/**
 * What the Gallery can be narrowed down to: men and women, people by name, and every kind of card things were made with,
 * each with how many there are. The rows' tabs and the buttons are at the bottom, in the thumb's reach.
 *
 * @param found How many items it comes to
 * @param sorted How many of [total] items have cards to go by
 * @param unread How many older files are still to be looked at
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FindByCardsSheet(
    filter: CardFilter,
    choices: CardFilter.Choices,
    found: Int,
    sorted: Int,
    total: Int,
    unread: Int,
    onChange: (CardFilter) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val changes by PeopleStorage.changes.collectAsState()
    val people = remember(changes) { PeopleStorage(context).people() }
    var tab by rememberSaveable { mutableStateOf(CardRow.WHO) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)
        ) {
            Text(stringResource(R.string.find_cards), style = MaterialTheme.typography.titleLarge)
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 360.dp).verticalScroll(rememberScrollState())
            ) {
                val sections = tab.sections.filter { choices.cards[it] != null }
                if (tab == CardRow.WHO) {
                    if (choices.sexes.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        choices.sexes.forEach { (sex, count) ->
                            FilterChip(
                                selected = sex in filter.sexes,
                                onClick = { onChange(filter.toggle(sex)) },
                                label = { Text(counted(sexLabel(sex), count)) },
                                leadingIcon = { SexSymbol(sex, Modifier.size(18.dp)) }
                            )
                        }
                    }
                    if (choices.people.size > 1) Hint(stringResource(R.string.find_cards_together))
                    Chips {
                        choices.people.forEach { (who, count) ->
                            val card = Card(who.id, "People", counted(who.name, count, who.id in filter.people), kind = CardKind.PERSON, personId = who.id, sex = who.sex)
                            Pick(card, who.id in filter.people, people, 24) { onChange(filter.toggle(who.id)) }
                        }
                    }
                }
                sections.forEach { section ->
                    Text(stringResource(sectionLabel(section)), style = MaterialTheme.typography.titleSmall)
                    Chips {
                        choices.cards.getValue(section).forEach { (used, count) ->
                            val on = section to used.name in filter.cards
                            Pick(Card(used.name, section, counted(used.name, count, on)), on, people, 12) { onChange(filter.toggle(used)) }
                        }
                    }
                }
                if (sections.isEmpty() && (tab != CardRow.WHO || choices.sexes.isEmpty() && choices.people.isEmpty())) Hint(stringResource(R.string.find_cards_none))
            }
            Hint(
                if (unread > 0) stringResource(R.string.find_cards_reading, unread)
                else stringResource(R.string.find_cards_sorted, sorted, total)
            )
            TrayTabs(tab) { tab = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onChange(CardFilter()) }, enabled = !filter.isEmpty) { Text(stringResource(R.string.button_clear)) }
                Button(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.find_cards_show, found)) }
            }
        }
    }
}

private fun counted(name: String, count: Int, on: Boolean = false) = (if (on) "✓ " else "") + "$name · $count"

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
private fun Pick(card: Card, on: Boolean, people: List<PeopleStorage.Person>, corner: Int, onToggle: () -> Unit) = CardChip(
    card, people, highlighted = on,
    modifier = Modifier.clip(RoundedCornerShape(corner.dp)).toggleable(on, role = Role.Checkbox) { onToggle() }
)
