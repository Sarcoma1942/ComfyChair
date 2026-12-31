package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.model.PromptHelp
import sh.hnet.comfychair.model.PromptKind
import sh.hnet.comfychair.ui.components.config.CommonGenerationState
import sh.hnet.comfychair.util.PromptHelper
import sh.hnet.comfychair.util.TextWriter
import sh.hnet.comfychair.util.Versions
import sh.hnet.comfychair.viewmodel.ReferenceToVideoUiState
import sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel
import sh.hnet.comfychair.viewmodel.TextToImageUiState
import sh.hnet.comfychair.viewmodel.TextToImageViewModel

@Composable
private fun nameOf(kind: PromptKind): String = stringResource(
    when (kind) {
        PromptKind.SDXL -> R.string.help_sdxl
        PromptKind.PONY -> R.string.help_pony
        PromptKind.ILLUSTRIOUS -> R.string.help_illustrious
        PromptKind.SENTENCES -> R.string.help_sentences
        PromptKind.H3 -> R.string.help_h3
    }
)

/** How the model of [state] wants to be told, as it's set now. */
@Composable
fun promptKindOf(state: CommonGenerationState): PromptKind? {
    val context = LocalContext.current
    remember { PromptHelper.ensureLoaded(context) }
    val kinds by PromptHelper.kinds.collectAsState()
    return remember(kinds, state.selectedCheckpoint, state.selectedUnet, state.selectedWorkflow) { PromptHelper.kindOf(state) }
}

/** How many words [text] has, and whether that suits the model it's for ([kind]). */
@Composable
fun WordCount(text: String, kind: PromptKind?, modifier: Modifier = Modifier) {
    val words = remember(text) { PromptHelp.count(text) }
    if (words == 0) return
    val count = pluralStringResource(R.plurals.words, words, words)
    val tooLong = kind != null && kind.most in 1..<words
    val advice = when {
        kind == null -> null
        tooLong -> stringResource(R.string.words_too_long, nameOf(kind), kind.best.last)
        kind.isSdxl && words > kind.best.last -> stringResource(R.string.words_long, nameOf(kind), kind.best.last)
        kind.isSdxl && words >= kind.best.first -> stringResource(R.string.words_good, nameOf(kind))
        kind == PromptKind.H3 && words < kind.best.first -> stringResource(R.string.words_h3)
        kind == PromptKind.H3 && words in kind.best -> stringResource(R.string.words_good, nameOf(kind))
        else -> null
    }
    Text(
        listOfNotNull(count, advice).joinToString(" · "), style = MaterialTheme.typography.labelSmall, modifier = modifier,
        color = if (tooLong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/**
 * The button that has [now] written out, how that's going, and the way back to the user's own words.
 *
 * @param key Of the job and of the versions there are
 * @param label What the button says before anything is written
 * @param onWrite Has an idea written out: what's there now, or the user's own words behind it for another try
 * @param read The answer in use, null when there's nothing in it: it's given what was asked with and has the new words shown
 * @param onVersion Shows other words
 * @param beside After the button
 */
@Composable
private fun Helper(
    key: String, now: PromptHelp.Answer, label: String, onWrite: (PromptHelp.Answer) -> Unit, read: (answer: String, data: JSONObject) -> PromptHelp.Answer?,
    onVersion: (PromptHelp.Answer) -> Unit, modifier: Modifier = Modifier, beside: @Composable () -> Unit = {}
) {
    val context = LocalContext.current
    remember { PromptHelper.ensureLoaded(context) }
    val jobs by TextWriter.jobs.collectAsState()
    val job = jobs.firstOrNull { it.key == key }
    val versions by PromptHelper.versions.collectAsState()
    val both = versions[key]
    // It may have come in while another page was shown
    LaunchedEffect(job?.answer) {
        if (job?.answer == null) return@LaunchedEffect
        val done = TextWriter.take(key) ?: return@LaunchedEffect
        val data = JSONObject(done.data)
        val written = read(done.answer.orEmpty(), data) ?: return@LaunchedEffect TextWriter.failed(context, key)
        val asked = PromptHelp.Answer(data.optString("idea"), data.optString("negative"))
        // What was typed meanwhile isn't lost; another try leaves the user's own words behind both
        val mine = if (now.prompt == data.optString("shown") || now.prompt.isBlank()) asked else now
        PromptHelper.keep(key, Versions(mine, written))
    }
    if (job != null && job.running) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = modifier.heightIn(min = 48.dp)) {
            CircularProgressIndicator(Modifier.padding(start = 8.dp).size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.help_writing), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f, fill = false))
            IconButton(onClick = { TextWriter.cancel(job.id) }) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.details_stop)) }
        }
        return
    }
    val isWritten = both != null && now.prompt == both.written.prompt
    Column(modifier) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = { onWrite(if (isWritten) both.mine else now) }, enabled = now.prompt.isNotBlank()) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(if (isWritten) stringResource(R.string.polish_again) else label, modifier = Modifier.padding(start = 8.dp))
            }
            beside()
            if (both != null && now.prompt == both.mine.prompt) TextButton(onClick = { onVersion(both.written) }) { Text(stringResource(R.string.polish_new)) }
            else if (isWritten) TextButton(onClick = { onVersion(both.mine) }) { Text(stringResource(R.string.polish_mine)) }
        }
        job?.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 8.dp)) }
    }
}

/** Under the prompt for pictures: has a rough idea written out for the model that's chosen, its negative prompt too. */
@Composable
fun PictureHelp(state: TextToImageUiState, viewModel: TextToImageViewModel, modifier: Modifier = Modifier) {
    if (!state.capabilities.hasPositivePrompt) return
    val context = LocalContext.current
    val known = promptKindOf(state)
    val kind = known?.takeIf { it != PromptKind.H3 } ?: PromptKind.SDXL
    val negative = state.capabilities.hasNegativePrompt
    var choosing by remember { mutableStateOf(false) }
    // Not a function in here: Compose takes one for unchanged after another workflow is chosen, and the negative prompt was left as it was
    val show: (PromptHelp.Answer) -> Unit = { words ->
        viewModel.onPositivePromptChange(words.prompt)
        if (negative) viewModel.onNegativePromptChange(words.negative)
    }
    Column(modifier) {
        Helper(
            PromptHelper.PICTURE, PromptHelp.Answer(state.positivePrompt, state.negativePrompt), stringResource(R.string.help_write_for, nameOf(kind)),
            onWrite = { mine ->
                val data = JSONObject().put("idea", mine.prompt).put("negative", mine.negative).put("shown", state.positivePrompt).put("kind", kind.name)
                val question = PromptHelp.picture(kind, mine.prompt, negative, state.width.toIntOrNull() ?: 0, state.height.toIntOrNull() ?: 0)
                // Before the pictures that wait: they'd be of the words as they were
                TextWriter.start(context, PromptHelper.PICTURE, question, emptyList(), data.toString(), PromptHelp.PICTURE_LENGTH, PromptHelp.FOLDER, front = true)
            },
            read = { answer, data ->
                PromptHelp.readPicture(PromptKind.of(data.optString("kind")) ?: PromptKind.SDXL, answer, data.optString("idea"), data.optString("negative"))?.also(show)
            },
            onVersion = show
        ) {
            Box {
                IconButton(onClick = { choosing = true }) { Icon(Icons.Rounded.ArrowDropDown, contentDescription = stringResource(R.string.help_kind)) }
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    PromptKind.PICTURES.forEach { one ->
                        DropdownMenuItem(text = { Text(nameOf(one)) }, leadingIcon = { RadioButton(selected = one == kind, onClick = null) }, onClick = {
                            choosing = false
                            PromptHelper.setKind(state, one)
                        })
                    }
                }
            }
        }
        val cfg = state.cfg.toDoubleOrNull()
        if (negative && state.capabilities.hasCfg && cfg != null && cfg <= 1.0 && state.negativePrompt.isNotBlank()) {
            Text(stringResource(R.string.help_cfg), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** What tiny clips are made of: the [cards] on Create, or an idea typed here, which is written out for MiniMax H3. */
@Composable
fun ColumnScope.ClipSource(state: ReferenceToVideoUiState, viewModel: ReferenceToVideoViewModel, cards: String) {
    val context = LocalContext.current
    remember { PromptHelper.ensureLoaded(context) }
    val idea by PromptHelper.idea.collectAsState()
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf(false to R.string.help_cards, true to R.string.help_idea).forEachIndexed { i, (which, label) ->
            SegmentedButton(selected = idea.on == which, onClick = { PromptHelper.changeIdea { it.copy(on = which) } }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(stringResource(label), maxLines = 1) }
        }
    }
    if (!idea.on) {
        if (cards.isNotBlank()) Text(stringResource(R.string.preview_from, cards), style = MaterialTheme.typography.titleSmall)
        return
    }
    val people = state.createBoard.people
    // Straight from the store it'd be a moment late, and quick typing loses letters
    var text by remember { mutableStateOf(idea.text) }
    LaunchedEffect(Unit) { PromptHelper.idea.collect { text = it.text } }
    OutlinedTextField(
        text, { typed ->
            text = typed
            PromptHelper.changeIdea { it.copy(text = typed) }
        },
        label = { Text(stringResource(R.string.help_idea_hint)) }, supportingText = { WordCount(text, PromptKind.H3) },
        minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth()
    )
    Helper(
        PromptHelper.CLIP, PromptHelp.Answer(idea.text), stringResource(R.string.help_write_for, nameOf(PromptKind.H3)),
        onWrite = { viewModel.writeIdea(it.prompt) }, read = viewModel::readIdea,
        onVersion = { version -> PromptHelper.changeIdea { it.copy(text = version.prompt) } }
    )
    LoraHints(idea.text, state.createBoard.loras, LoraFor.H3) { viewModel.useLora(it) }
    if (people.isNotEmpty()) Row(
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(idea.people, role = Role.Switch) { on -> PromptHelper.changeIdea { it.copy(people = on) } }
    ) {
        Text(stringResource(R.string.help_people, people.joinToString(", ") { it.name }), modifier = Modifier.weight(1f))
        Switch(checked = idea.people, onCheckedChange = null)
    }
    if (remember(idea, state) { viewModel.ideaIsOld(state) }) Text(stringResource(R.string.help_old), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}
