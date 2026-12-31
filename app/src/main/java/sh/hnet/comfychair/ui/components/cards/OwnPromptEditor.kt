package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.PromptKind
import sh.hnet.comfychair.viewmodel.BoardJob
import sh.hnet.comfychair.viewmodel.ReferenceToVideoUiState
import sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel
import androidx.compose.material3.TextButton

/** Whether the board's own prompt is being typed: everything else then makes room for it above the keyboard. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun typingOwnPrompt(state: ReferenceToVideoUiState): Boolean = state.boardMode && state.board.own?.on == true && WindowInsets.isImeVisible

/**
 * The board's prompt as the user's own text, in place of the cards: what they came to, to change freely. The names of
 * the pictures, clips and people that go along are below it, to put in with a tap.
 */
@Composable
fun OwnPromptEditor(state: ReferenceToVideoUiState, viewModel: ReferenceToVideoViewModel, modifier: Modifier = Modifier) {
    val job = remember(state) { viewModel.boardJob(state) }
    // Typing is the field's own business; only renumbered tags bring in the text anew
    var field by remember(state.editMode, state.sceneId, job.tags, state.board.own?.version) { mutableStateOf(TextFieldValue(job.prompt, TextRange(job.prompt.length))) }
    fun change(value: TextFieldValue) {
        val typed = value.text != field.text
        field = value
        if (typed) viewModel.writeOwn(value.text)
    }
    fun insert(tag: String) {
        val at = field.selection
        val before = field.text.substring(0, at.min)
        val after = field.text.substring(at.max)
        val put = (if (before.isEmpty() || before.last().isWhitespace()) "" else " ") + tag + (if (after.isEmpty() || after.first().isLetterOrDigit()) " " else "")
        change(TextFieldValue(before + put + after, TextRange(before.length + put.length)))
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!typingOwnPrompt(state)) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.board_own_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(start = 4.dp)
            )
            FilledTonalButton(onClick = { viewModel.useOwn(false) }) { Text(stringResource(R.string.board_own_back)) }
        }
        if (!typingOwnPrompt(state) && !state.editMode) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DetailsButton(state, viewModel, Modifier.weight(1f, fill = false))
            if (state.board.own?.before != null) TextButton(onClick = viewModel::undoDetails) { Text(stringResource(R.string.details_undo)) }
        }
        OutlinedTextField(
            value = field,
            onValueChange = ::change,
            textStyle = MaterialTheme.typography.bodyMedium,
            label = { Text(stringResource(R.string.board_own_title)) },
            supportingText = { WordCount(field.text, if (state.stillMode || state.editMode) null else PromptKind.H3) },
            modifier = Modifier.fillMaxWidth().weight(1f)
        )
        if (job.references.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                val people = state.board.people.associate { it.id to it.name }
                job.references.forEach { item ->
                    val id = if (state.editMode && item.id == state.editItem?.id) BoardJob.EDITED else item.id
                    job.tags[id].orEmpty().forEach { tag ->
                        // A person's photo is named by their card
                        val name = people[item.id.substringBefore('/')]
                        AssistChip(onClick = { insert(tag) }, label = {
                            Text(if (name == null) tag else "$tag $name", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        })
                    }
                }
            }
        }
    }
}
