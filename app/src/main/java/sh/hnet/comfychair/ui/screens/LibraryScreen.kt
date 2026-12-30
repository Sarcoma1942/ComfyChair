package sh.hnet.comfychair.ui.screens

import androidx.compose.ui.text.style.TextAlign
import sh.hnet.comfychair.ui.components.cards.rememberLoras
import sh.hnet.comfychair.ui.components.cards.LoraSheet
import sh.hnet.comfychair.ui.components.cards.LoraPicker
import sh.hnet.comfychair.ui.components.cards.LoraLook
import sh.hnet.comfychair.ui.components.cards.LoraChip
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.ui.components.cards.onPage
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.CardRow
import sh.hnet.comfychair.navigation.MainRoute
import sh.hnet.comfychair.storage.CardLibrary
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.ui.components.cards.CardChip
import sh.hnet.comfychair.ui.components.cards.CardSheet
import sh.hnet.comfychair.ui.components.cards.PhotoButtons
import sh.hnet.comfychair.ui.components.cards.Face
import sh.hnet.comfychair.ui.components.cards.OwnLook
import sh.hnet.comfychair.ui.components.cards.RowLook
import sh.hnet.comfychair.ui.components.cards.SexSymbol
import sh.hnet.comfychair.ui.components.cards.newCard
import sh.hnet.comfychair.ui.components.generation.PersonSheet
import sh.hnet.comfychair.ui.navigation.LocalTabReselects

/** The library: the people and cards that are dragged into Create and Edit, set up once here. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { CardLibrary.ensureLoaded(context) }
    val cards by CardLibrary.cards.collectAsState()
    val changes by PeopleStorage.changes.collectAsState()
    val people by produceState(emptyList<PeopleStorage.Person>(), changes) {
        value = withContext(Dispatchers.IO) { PeopleStorage(context).people() }
    }
    var editing by remember { mutableStateOf<Pair<Card, Boolean>?>(null) }
    // The person being changed, or a new one (null inside)
    var personOpen by remember { mutableStateOf<List<String?>>(emptyList()) }
    val scroll = rememberScrollState()
    val reselects = LocalTabReselects.current
    LaunchedEffect(reselects) { reselects.collect { if (it == MainRoute.Library) scroll.animateScrollTo(0) } }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)
    ) {
        Text(stringResource(R.string.library_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.library_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PhotoButtons()
        RowLook.entries.forEach { look ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Icon(look.icon, contentDescription = null, tint = look.onPage(), modifier = Modifier.size(22.dp))
                Text(
                    stringResource(shelfLabel(look.row)),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(start = 8.dp)
                )
                // New people have their place beside the faces
                if (look != RowLook.WHO) TextButton(onClick = { editing = newCard(look.row) to true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(if (look == RowLook.WEAR) R.string.card_new_clothes else R.string.card_new), modifier = Modifier.padding(start = 4.dp))
                }
            }
            if (look == RowLook.WHO) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    people.forEach { person ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).clickable { personOpen = listOf(person.id) }.padding(4.dp)
                        ) {
                            Face(person.id, person.sex, people, 60.dp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(person.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                SexSymbol(person.sex, Modifier.size(16.dp))
                            }
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).clickable { personOpen = listOf(null) }.padding(4.dp)
                    ) {
                        Box(Modifier.size(60.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(32.dp)) }
                        Text(stringResource(R.string.people_new), style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cards.filter { it.row == look.row && OwnLook.of(it.section) == null }.forEach { card ->
                    CardChip(card, people, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { editing = card to false })
                }
            }
            OwnLook.of(look.row)?.let { own ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Icon(own.icon, contentDescription = null, tint = own.onPage(), modifier = Modifier.size(22.dp))
                    Text(stringResource(own.shelf), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
                    TextButton(onClick = { editing = newCard(own) to true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(own.new), modifier = Modifier.padding(start = 4.dp))
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    cards.filter { it.section == own.section }.forEach { card ->
                        CardChip(card, people, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { editing = card to false })
                    }
                }
            }
        }
        LoraShelfPart()
        Spacer(Modifier.size(24.dp))
    }

    editing?.let { (card, new) ->
        CardSheet(
            card, stringResource(if (new) R.string.card_new else R.string.card_change),
            onDismiss = { editing = null },
            onSave = {
                editing = null
                CardLibrary.save(it)
            },
            onDelete = if (new) null else ({
                editing = null
                CardLibrary.remove(card.id)
            })
        )
    }
    if (personOpen.isNotEmpty()) PersonSheet(personOpen.first(), onDismiss = { personOpen = emptyList() })
}

/** The LoRAs with a note or words of their own, and the way to all of them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoraShelfPart() {
    val shelf = rememberLoras(LoraFor.H3)
    var all by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf<String?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Icon(LoraLook.icon, contentDescription = null, tint = LoraLook.onPage(), modifier = Modifier.size(22.dp))
        Text(stringResource(R.string.lora_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
        TextButton(onClick = { all = true }) { Text(stringResource(R.string.tray_all)) }
    }
    val noted = shelf.names.filter { shelf.note(it).isNotBlank() }
    if (noted.isEmpty()) Text(stringResource(R.string.lora_library_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        noted.forEach { name -> LoraChip(name, Modifier.clip(RoundedCornerShape(12.dp)).clickable { opened = name }, note = shelf.note(name)) }
    }
    if (all) LoraPicker(null, LoraFor.H3, onDismiss = { all = false })
    opened?.let { LoraSheet(it, onDismiss = { opened = null }) }
}

private fun shelfLabel(row: CardRow): Int = when (row) {
    CardRow.WHO -> R.string.shelf_people
    CardRow.WEAR -> R.string.shelf_wear
    CardRow.WHERE -> R.string.shelf_places
    CardRow.WHAT -> R.string.shelf_actions
    CardRow.HOW -> R.string.shelf_how
    CardRow.SOUNDS -> R.string.shelf_sounds
}
