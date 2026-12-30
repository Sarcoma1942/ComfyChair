package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Board
import sh.hnet.comfychair.model.CardRow
import sh.hnet.comfychair.model.Surprise
import sh.hnet.comfychair.storage.CardLibrary
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.storage.SurpriseStorage

/**
 * Surprise me: people and cards of the library are ticked, and different mixes of them are made in one go, on top of
 * what's on the board. The mixes are shown before anything is made.
 *
 * @param onTry Puts one mix on the board instead
 * @param onPreview Makes tiny previews of them; null where there are none
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SurpriseSheet(
    board: Board,
    people: List<PeopleStorage.Person>,
    still: Boolean,
    onDismiss: () -> Unit,
    onTry: (Surprise.Mix) -> Unit,
    onMake: (List<Surprise.Mix>) -> Unit,
    onPreview: ((List<Surprise.Mix>) -> Unit)? = null
) {
    val context = LocalContext.current
    val library by CardLibrary.cards.collectAsState()
    var choice by remember { mutableStateOf(SurpriseStorage.load(context)) }
    LaunchedEffect(choice) { SurpriseStorage.save(context, choice) }
    var tab by rememberSaveable { mutableStateOf(CardRow.WHO) }
    var seed by rememberSaveable { mutableIntStateOf(Random.nextInt()) }
    val mixes = remember(choice, seed, board, people, library) {
        choice.mixes(board, people.map { it.card(it.id) }, library, Random(seed), people.associate { it.id to it.wardrobe }, CardLibrary::newId)
    }
    CardSheetFrame(stringResource(R.string.surprise_title), onDismiss) {
        Text(stringResource(R.string.surprise_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TrayTabs(tab) { tab = it }
        if (tab == CardRow.WHO && people.isNotEmpty()) {
            val ids = people.mapTo(HashSet()) { it.id }
            Heading(stringResource(R.string.surprise_people), ticked = choice.people.count { it in ids }, all = ids.size) { on ->
                choice = choice.copy(people = if (on) ids else emptySet())
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                people.forEach { person ->
                    val on = person.id in choice.people
                    CardChip(person.card(person.id), people, highlighted = on, modifier = Modifier.tick(on) {
                        choice = choice.copy(people = if (it) choice.people + person.id else choice.people - person.id)
                    })
                }
            }
            val here = choice.people.count { it in ids }
            if (here > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.surprise_together), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                (1..minOf(here, Surprise.TOGETHER)).forEach { n ->
                    FilterChip(selected = choice.together.coerceAtMost(here) == n, onClick = { choice = choice.copy(together = n) }, label = { Text("$n") })
                }
            }
        }
        if (tab == CardRow.WEAR && people.any { it.id in choice.people && (it.wardrobe.outfits.isNotEmpty() || it.wardrobe.hair.isNotEmpty()) }) {
            FilterChip(selected = choice.dress, onClick = { choice = choice.copy(dress = !choice.dress) }, label = { Text(stringResource(R.string.surprise_dress)) })
        }
        tab.sections.forEach { section ->
            val cards = library.filter { !it.isPerson && it.section == section }
            if (cards.isNotEmpty()) {
                val ids = cards.mapTo(HashSet()) { it.id }
                Heading(
                    stringResource(sectionLabel(section)),
                    ticked = choice.cards.count { it in ids }, all = ids.size
                ) { on -> choice = choice.copy(cards = if (on) choice.cards + ids else choice.cards - ids) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    cards.forEach { card ->
                        val on = card.id in choice.cards
                        CardChip(card, people, highlighted = on, modifier = Modifier.tick(on) {
                            choice = choice.copy(cards = if (it) choice.cards + card.id else choice.cards - card.id)
                        })
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.surprise_count), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            fun count(n: Int) { choice = choice.copy(count = n.coerceIn(1, Surprise.MAX)) }
            TextButton(onClick = { count(choice.count - 1) }, enabled = choice.count > 1) { Text("−", style = MaterialTheme.typography.titleLarge) }
            Text("${choice.count}", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { count(choice.count + 1) }, enabled = choice.count < Surprise.MAX) { Text("+", style = MaterialTheme.typography.titleLarge) }
        }
        val leftOut = remember(choice, board, people, library) { choice.leftOut(board, people.map { it.card(it.id) }, library) }
        if (leftOut.isNotEmpty()) Text(
            stringResource(R.string.surprise_takes_two, leftOut.take(3).joinToString(", ") { it.name } + if (leftOut.size > 3) "…" else ""),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary
        )
        if (mixes.isEmpty()) {
            Text(stringResource(R.string.surprise_nothing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (mixes.size < choice.count) pluralStringResource(R.plurals.surprise_only, mixes.size, mixes.size) else stringResource(R.string.surprise_list),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { seed = Random.nextInt() }) { Text(stringResource(R.string.surprise_again)) }
            }
            Column {
                mixes.forEachIndexed { i, mix ->
                    Text(
                        "${i + 1}. " + mix.names.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onTry(mix) }.padding(horizontal = 8.dp, vertical = 10.dp)
                    )
                }
            }
        }
        if (onPreview != null) FilledTonalButton(onClick = { onPreview(mixes) }, enabled = mixes.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text(mixes.size.coerceAtLeast(1).let { pluralStringResource(R.plurals.preview_make, it, it) })
        }
        Button(onClick = { onMake(mixes) }, enabled = mixes.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            val n = mixes.size.coerceAtLeast(1)
            Text(pluralStringResource(if (still) R.plurals.surprise_make_pictures else R.plurals.surprise_make_videos, n, n))
        }
    }
}

/** A kind of card: how many are ticked, and a way to tick them all or none. */
@Composable
private fun Heading(title: String, ticked: Int, all: Int, onAll: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(if (ticked == 0) title else "$title ($ticked)", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        TextButton(onClick = { onAll(ticked < all) }) { Text(stringResource(if (ticked < all) R.string.surprise_all else R.string.surprise_none)) }
    }
}

private fun Modifier.tick(on: Boolean, onChange: (Boolean) -> Unit): Modifier =
    clip(RoundedCornerShape(12.dp)).toggleable(on, role = Role.Checkbox, onValueChange = onChange).alpha(if (on) 1f else 0.6f)
