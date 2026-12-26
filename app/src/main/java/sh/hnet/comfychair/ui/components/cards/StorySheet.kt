package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.StoryPlan

/**
 * A story to tell in a few words, to be laid out as scenes.
 *
 * @param people The names in the library: tapped, they're put in the story
 * @param onTell The story, and how many scenes to make of it (null: as many as it takes)
 * @param onDismiss Gets the story as it was left
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorySheet(initial: String, people: List<String>, onTell: (String, Int?) -> Unit, onDismiss: (String) -> Unit) {
    var story by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    var count by rememberSaveable { mutableStateOf<Int?>(null) }
    ModalBottomSheet(onDismissRequest = { onDismiss(story.text) }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)
        ) {
            Text(stringResource(R.string.story_tell), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.story_tell_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val names = remember(people) { people.distinct() }
            val example = stringResource(R.string.story_tell_example, names.getOrElse(0) { "Anna" }, names.getOrElse(1) { "Ben" })
            OutlinedTextField(
                value = story,
                onValueChange = { story = it },
                label = { Text(stringResource(R.string.story_tell_label)) },
                placeholder = { Text(example) },
                minLines = 4,
                maxLines = 10,
                modifier = Modifier.fillMaxWidth()
            )
            if (names.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                names.forEach { name ->
                    AssistChip(
                        onClick = {
                            val before = story.text.take(story.selection.min)
                            val after = story.text.drop(story.selection.max)
                            val put = (if (before.isEmpty() || before.last().isWhitespace()) "" else " ") + name + (if (after.firstOrNull()?.isLetterOrDigit() == false) "" else " ")
                            story = TextFieldValue(before + put + after, TextRange(before.length + put.length))
                        },
                        label = { Text(name) },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                }
            }
            Text(stringResource(R.string.story_tell_scenes), style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                (listOf<Int?>(null) + StoryPlan.COUNTS).forEach { n ->
                    FilterChip(selected = count == n, onClick = { count = n }, label = { Text(n?.toString() ?: stringResource(R.string.story_tell_auto)) })
                }
            }
            Button(onClick = { onTell(story.text.trim(), count) }, enabled = story.text.isNotBlank(), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.story_tell_go), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}
