package sh.hnet.comfychair.ui.components.cards

import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.model.Loras
import sh.hnet.comfychair.storage.LoraDetails
import sh.hnet.comfychair.ui.components.config.CommonGenerationState

/** What LoRAs should be made for to be of use with the models of [state]; [otherwise] when nothing says so. */
fun lorasFor(state: CommonGenerationState, otherwise: LoraFor = LoraFor.PICTURES): LoraFor =
    Loras.guess(state.selectedWorkflow + " " + state.selectedCheckpoint + " " + state.selectedUnet).takeIf { it != LoraFor.UNCLEAR } ?: otherwise

/** Those waved away under one prompt, by [Loras.key]; the same for the prompt and its editor. */
@Composable
fun rememberWavedAway(): MutableState<List<String>> = rememberSaveable { mutableStateOf(emptyList()) }

/**
 * Offers the LoRAs whose tags are in [prompt], to put on with a tap; nothing is put on by itself. There's nothing to see
 * while there are none. One that's waved away comes back when its tag is written anew.
 *
 * @param used Those that are on already
 * @param wanted What they have to be made for
 */
@Composable
fun LoraHints(
    prompt: String, used: List<LoraSelection>, wanted: LoraFor, modifier: Modifier = Modifier, away: MutableState<List<String>> = rememberWavedAway(), onUse: (LoraSelection) -> Unit
) {
    val context = LocalContext.current
    val shelf = rememberLoras(wanted)
    val details by LoraDetails.all.collectAsState()
    val finders = remember(shelf, details) {
        shelf.suiting.distinctBy(Loras::key).mapNotNull { name -> Loras.tags(LoraDetails.of(name).tags).ifEmpty { null }?.let { tags -> name to tags.map { it to Loras.finder(it) } } }
    }
    val found = remember(finders, prompt) {
        if (prompt.isBlank()) emptyList() else finders.mapNotNull { (name, tags) -> tags.firstOrNull { it.second.containsMatchIn(prompt) }?.let { name to it.first } }
    }
    var gone by away
    LaunchedEffect(found) { gone = gone.filter { one -> found.any { Loras.key(it.first) == one } } }
    val offered = found.filterNot { (name, _) -> Loras.has(used, name) || Loras.key(name) in gone }
    if (offered.isEmpty()) return

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
    ) {
        offered.forEach { (name, tag) ->
            key(name) {
                Hint(name, tag, onUse = {
                    val lora = loraToUse(name)
                    if (used.size >= LoraSelection.MAX_CHAIN_LENGTH) Toast.makeText(context, context.getString(R.string.lora_full, LoraSelection.MAX_CHAIN_LENGTH), Toast.LENGTH_LONG).show()
                    else {
                        onUse(lora)
                        Toast.makeText(context, context.getString(R.string.lora_hint_on, Loras.label(name), strengthText(lora.strength)), Toast.LENGTH_SHORT).show()
                    }
                }, onAway = { gone = gone + Loras.key(name) })
            }
        }
    }
}

@Composable
private fun Hint(name: String, tag: String, onUse: () -> Unit, onAway: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(shape).border(1.dp, LoraLook.onPage(), shape).clickable(role = Role.Button, onClick = onUse).heightIn(min = 44.dp).padding(start = 10.dp)
    ) {
        Icon(LoraLook.icon, contentDescription = null, tint = LoraLook.onPage(), modifier = Modifier.size(18.dp))
        Column(Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp).widthIn(max = 200.dp)) {
            Text(stringResource(R.string.lora_hint_add, Loras.label(name)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.lora_hint_why, tag), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onAway, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.lora_hint_away, Loras.label(name)), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}
