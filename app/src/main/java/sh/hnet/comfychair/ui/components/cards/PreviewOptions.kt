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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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

/** How previews are made: how small, how many at a time, and how close the whole clip stays to one; with [page], how they're shown too. A test says itself how many it makes. */
@Composable
fun ColumnScope.PreviewOptions(page: Boolean = false, testing: Boolean = false) {
    val choice by PreviewMaker.choice.collectAsState()
    PreviewSizes()
    Pick(R.string.preview_close, R.string.preview_close_about, PreviewChoice.REDRAWS, listOf(R.string.preview_close_most, R.string.preview_close_middle, R.string.preview_close_detail), choice.redraw) {
        PreviewMaker.choose(choice.copy(redraw = it))
    }
    if (page) {
        Text(stringResource(R.string.preview_across), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PreviewChoice.ACROSS.forEach { n -> FilterChip(selected = choice.across == n, onClick = { PreviewMaker.choose(choice.copy(across = n)) }, label = { Text("$n") }) }
        }
    }
    if (!testing) {
        Text(stringResource(R.string.preview_count), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PreviewChoice.COUNTS.forEach { n -> FilterChip(selected = choice.count == n, onClick = { PreviewMaker.choose(choice.copy(count = n)) }, label = { Text("$n") }) }
        }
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

/** How small the previews are. */
@Composable
private fun PreviewSizes() {
    val choice by PreviewMaker.choice.collectAsState()
    Pick(R.string.preview_size, R.string.preview_size_about, PreviewChoice.SIZES, listOf(R.string.preview_size_smallest, R.string.preview_size_tiny, R.string.preview_size_small, R.string.preview_size_larger), choice.megapixels) {
        PreviewMaker.choose(choice.copy(megapixels = it))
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
 * @param onShow To the previews there are; null on their own page
 * @param onTest To where LoRAs are tested; null where that's not a step away
 * @param onCards To Create, in place of making any while there's nothing on it
 */
@Composable
fun PreviewStartSheet(ready: Boolean, onDismiss: () -> Unit, onMake: () -> Unit, onShow: (() -> Unit)? = null, onTest: (() -> Unit)? = null, cards: String = "", onCards: (() -> Unit)? = null) {
    val context = LocalContext.current
    remember { PreviewMaker.ensureLoaded(context) }
    val sets by PreviewMaker.sets.collectAsState()
    val choice by PreviewMaker.choice.collectAsState()
    CardSheetFrame(stringResource(R.string.preview_title), onDismiss, footer = { StartButton(ready, choice.count, onCards, onMake) }) {
        Text(stringResource(R.string.preview_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (cards.isNotBlank()) Text(stringResource(R.string.preview_from, cards), style = MaterialTheme.typography.titleSmall)
        PreviewOptions()
        if (onTest != null) OutlinedButton(onClick = onTest, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.test_title)) }
        if (onShow != null && sets.any { !it.compared }) OutlinedButton(onClick = onShow, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.preview_show)) }
    }
}

@Composable
private fun StartButton(ready: Boolean, count: Int, onCards: (() -> Unit)?, onMake: () -> Unit) {
    if (!ready && onCards != null) Button(onClick = onCards, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.preview_cards_first)) }
    else Button(onClick = onMake, enabled = ready && count > 0, modifier = Modifier.fillMaxWidth()) {
        // Nothing is picked for the test yet
        Text(if (count == 0) stringResource(R.string.test_title) else pluralStringResource(R.plurals.preview_make, count, count))
    }
}

/**
 * What's to be tested on the cards.
 *
 * @param cards What's on Create now
 * @param onMake Tests these
 */
@Composable
fun ClipTestSheet(ready: Boolean, cards: String, onDismiss: () -> Unit, onCards: () -> Unit, onMake: (List<LoraSelection>) -> Unit) = TestStartSheet(
    LoraFor.H3, pictures = false, onDismiss, footer = { loras -> StartButton(ready, if (loras.isEmpty()) 0 else loras.size + 1, onCards) { onMake(loras) } },
    // The rest is under the page's Options
    below = { PreviewSizes() }
) { if (cards.isNotBlank()) Text(stringResource(R.string.preview_from, cards), style = MaterialTheme.typography.titleSmall) }

/**
 * LoRAs for [wanted] to be tested beside each other, or one of them at several strengths; always with one clip or
 * picture that has none of them.
 *
 * @param pictures It's pictures that are made, not clips
 * @param footer Starts it, given what's chosen
 * @param above What they're tested on
 */
@Composable
fun TestStartSheet(
    wanted: LoraFor, pictures: Boolean, onDismiss: () -> Unit, footer: @Composable (List<LoraSelection>) -> Unit,
    below: @Composable ColumnScope.(List<LoraSelection>) -> Unit = {}, above: @Composable ColumnScope.() -> Unit
) {
    val shelf = rememberLoras(wanted)
    var strong by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(emptyList<String>()) }
    var one by remember { mutableStateOf<String?>(null) }
    var strengths by remember { mutableStateOf(Loras.FIRST_STRENGTHS) }
    val loras = if (strong) one?.let { name -> strengths.map { LoraSelection(name, it) } }.orEmpty() else tried.map(::loraToUse)
    CardSheetFrame(stringResource(R.string.test_title), onDismiss, footer = { footer(loras) }) {
        above()
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf(false to R.string.test_loras, true to R.string.test_strengths).forEachIndexed { i, (which, label) ->
                SegmentedButton(selected = strong == which, onClick = { strong = which }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(stringResource(label), maxLines = 1) }
            }
        }
        val about = if (pictures) { if (strong) R.string.test_strengths_pictures else R.string.test_loras_pictures } else if (strong) R.string.lora_strengths_about else R.string.lora_compare_about
        Text(stringResource(about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (shelf.suiting.isEmpty() && !shelf.loading) Text(stringResource(if (shelf.names.isEmpty()) R.string.lora_none else if (pictures) R.string.test_none_fit else R.string.lora_none_h3))
        if (strong) {
            PickLoras(shelf, listOfNotNull(one)) { name -> one = name.takeIf { it != one } }
            if (one != null) PickStrengths(strengths) { strengths = it }
        } else PickLoras(shelf, tried) { name -> tried = if (name in tried) tried - name else tried + name }
        below(loras)
    }
}

/** The LoRAs that can be tested; those [chosen] are ticked. */
@Composable
private fun PickLoras(shelf: LoraShelf, chosen: List<String>, onTap: (String) -> Unit) {
    var find by remember { mutableStateOf("") }
    if (shelf.suiting.size > FEW) OutlinedTextField(find, { find = it }, label = { Text(stringResource(R.string.lora_find)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    val wish = find.trim()
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        items(shelf.suiting.filter { it in chosen || wish.isEmpty() || Loras.label(it).contains(wish, ignoreCase = true) || shelf.note(it).contains(wish, ignoreCase = true) }, key = { it }) { name ->
            FilterChip(selected = name in chosen, onClick = { onTap(name) }, label = { Text(Loras.label(name)) })
        }
    }
}

/** How strong a LoRA is tried; those [chosen] are ticked. */
@Composable
private fun PickStrengths(chosen: List<Float>, onChange: (List<Float>) -> Unit) {
    Text(stringResource(R.string.lora_strengths), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Loras.STRENGTHS.forEach { one ->
            FilterChip(selected = one in chosen, onClick = { onChange(if (one in chosen) chosen - one else (chosen + one).sorted()) }, label = { Text(strengthText(one)) })
        }
    }
}

/** More than these are easier found by name */
private const val FEW = 12
