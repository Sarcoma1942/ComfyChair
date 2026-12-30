package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.model.Loras
import sh.hnet.comfychair.model.PreviewChoice
import sh.hnet.comfychair.util.PreviewMaker

/** How previews are made: how small, how many at a time, and how close the whole clip stays to one; with [page], how they're shown too. */
@Composable
fun ColumnScope.PreviewOptions(page: Boolean = false) {
    val choice by PreviewMaker.choice.collectAsState()
    Pick(R.string.preview_size, R.string.preview_size_about, PreviewChoice.SIZES, listOf(R.string.preview_size_smallest, R.string.preview_size_tiny, R.string.preview_size_small, R.string.preview_size_larger), choice.megapixels) {
        PreviewMaker.choose(choice.copy(megapixels = it))
    }
    Pick(R.string.preview_close, R.string.preview_close_about, PreviewChoice.REDRAWS, listOf(R.string.preview_close_most, R.string.preview_close_middle, R.string.preview_close_detail), choice.redraw) {
        PreviewMaker.choose(choice.copy(redraw = it))
    }
    if (page) {
        Text(stringResource(R.string.preview_across), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PreviewChoice.ACROSS.forEach { n -> FilterChip(selected = choice.across == n, onClick = { PreviewMaker.choose(choice.copy(across = n)) }, label = { Text("$n") }) }
        }
    }
    Text(stringResource(R.string.preview_count), style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PreviewChoice.COUNTS.forEach { n -> FilterChip(selected = choice.count == n, onClick = { PreviewMaker.choose(choice.copy(count = n)) }, label = { Text("$n") }) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.preview_go_on), modifier = Modifier.weight(1f))
        Switch(checked = choice.goOn, onCheckedChange = { PreviewMaker.choose(choice.copy(goOn = it)) })
    }
    // Null while the server hasn't said
    val upscaler by produceState<String?>(null) {
        val client = ConnectionManager.clientOrNull ?: return@produceState
        value = withContext(Dispatchers.IO) { PreviewMaker.upscaler(client).orEmpty() }
    }
    upscaler?.let {
        Text(stringResource(if (it.isEmpty()) R.string.preview_no_upscaler else R.string.preview_upscaler), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Pick(title: Int, about: Int, values: List<Double>, labels: List<Int>, chosen: Double, onPick: (Double) -> Unit) {
    Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.zip(labels).forEach { (value, label) -> FilterChip(selected = value == chosen, onClick = { onPick(value) }, label = { Text(stringResource(label)) }) }
    }
}

/**
 * Before previews are made of the cards.
 *
 * @param cards What's on Create now, where that isn't in sight
 * @param comparing LoRAs can be compared: what's on Create is made of cards
 * @param onMake Makes them; of LoRAs to compare one without and one with each, else as many as chosen
 * @param onShow To the previews there are; null on their own page
 * @param onCards To Create, in place of making any while there's nothing on it
 */
@Composable
fun PreviewStartSheet(ready: Boolean, onDismiss: () -> Unit, onMake: (List<LoraSelection>) -> Unit, comparing: Boolean = true, onShow: (() -> Unit)? = null, cards: String = "", onCards: (() -> Unit)? = null) {
    val context = LocalContext.current
    remember { PreviewMaker.ensureLoaded(context) }
    val sets by PreviewMaker.sets.collectAsState()
    val choice by PreviewMaker.choice.collectAsState()
    var tried by remember { mutableStateOf(emptyList<String>()) }
    var strengths by remember { mutableStateOf(Loras.FIRST_STRENGTHS) }
    // One alone is tried at several strengths, more of them each at its own
    val loras = tried.singleOrNull()?.let { name -> strengths.map { LoraSelection(name, it) } }?.ifEmpty { null } ?: tried.map(::loraToUse)
    CardSheetFrame(stringResource(R.string.preview_title), onDismiss) {
        Text(stringResource(R.string.preview_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (cards.isNotBlank()) Text(stringResource(R.string.preview_from, cards), style = MaterialTheme.typography.titleSmall)
        if (comparing) {
            CompareLoras(tried) { tried = it }
            if (tried.size == 1) CompareStrengths(strengths) { strengths = it }
        }
        PreviewOptions()
        if (onShow != null && sets.isNotEmpty()) OutlinedButton(onClick = onShow, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.preview_show)) }
        if (!ready && onCards != null) Button(onClick = onCards, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.preview_cards_first)) }
        else {
            val count = if (loras.isEmpty()) choice.count else loras.size + 1
            Button(onClick = { onMake(loras) }, enabled = ready, modifier = Modifier.fillMaxWidth()) { Text(pluralStringResource(R.plurals.preview_make, count, count)) }
        }
    }
}

/** The LoRAs to try out beside each other; those [tried] are ticked. */
@Composable
private fun CompareLoras(tried: List<String>, onChange: (List<String>) -> Unit) {
    val shelf = rememberLoras(LoraFor.H3)
    if (shelf.suiting.isEmpty()) return
    var find by remember { mutableStateOf("") }
    Text(stringResource(R.string.lora_compare), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(R.string.lora_compare_about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (shelf.suiting.size > FEW) OutlinedTextField(find, { find = it }, label = { Text(stringResource(R.string.lora_find)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    val wish = find.trim()
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        items(shelf.suiting.filter { it in tried || wish.isEmpty() || Loras.label(it).contains(wish, ignoreCase = true) || shelf.note(it).contains(wish, ignoreCase = true) }, key = { it }) { name ->
            FilterChip(selected = name in tried, onClick = { onChange(if (name in tried) tried - name else tried + name) }, label = { Text(Loras.label(name)) })
        }
    }
}

/** How strong the one LoRA that's ticked is tried; those [chosen] are ticked. */
@Composable
private fun CompareStrengths(chosen: List<Float>, onChange: (List<Float>) -> Unit) {
    Text(stringResource(R.string.lora_strengths), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(R.string.lora_strengths_about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Loras.STRENGTHS.forEach { one ->
            FilterChip(selected = one in chosen, onClick = { onChange(if (one in chosen) chosen - one else (chosen + one).sorted()) }, label = { Text(strengthText(one)) })
        }
    }
}

/** More than these are easier found by name */
private const val FEW = 12
