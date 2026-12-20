package sh.hnet.comfychair.ui.components.generation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.DateFormat
import java.util.Date
import sh.hnet.comfychair.R
import sh.hnet.comfychair.storage.PromptHistoryStorage

/** The screen a history entry was submitted from, by the owner ID of its job. */
private fun ownerLabel(ownerId: String): Int? = when (ownerId) {
    "TEXT_TO_IMAGE" -> R.string.nav_text_to_image
    "IMAGE_TO_IMAGE" -> R.string.nav_image_to_image
    "TEXT_TO_VIDEO" -> R.string.nav_text_to_video
    "IMAGE_TO_VIDEO" -> R.string.nav_image_to_video
    "VIDEO_TO_VIDEO" -> R.string.nav_video_to_video
    "REFERENCE_TO_VIDEO" -> R.string.nav_reference_to_video
    "H3_STILL" -> R.string.nav_h3_still
    else -> null
}

/** A full-screen dialog with a title bar (close), the content, and an optional bottom row. */
@Composable
private fun ToolDialog(
    title: String,
    onDismiss: () -> Unit,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.content_description_close))
                    }
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
                }
                Column(Modifier.weight(1f).fillMaxWidth()) { content() }
                if (actions != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        content = actions
                    )
                }
            }
        }
    }
}

/**
 * The prompts of submitted jobs, newest first, from every screen: searched, tapped to use one, or removed.
 */
@Composable
fun PromptHistoryDialog(onUse: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val storage = remember { PromptHistoryStorage(context) }
    val entries = remember { mutableStateListOf<PromptHistoryStorage.Entry>().apply { addAll(storage.entries()) } }
    var query by remember { mutableStateOf("") }
    val shown = entries.filter { query.isBlank() || it.prompt.contains(query, ignoreCase = true) }
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    ToolDialog(
        title = stringResource(R.string.title_prompt_history),
        onDismiss = onDismiss,
        actions = {
            TextButton(
                onClick = {
                    storage.clear()
                    entries.clear()
                },
                enabled = entries.isNotEmpty()
            ) { Text(stringResource(R.string.button_prompt_history_clear)) }
        }
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            label = { Text(stringResource(R.string.label_server_log_filter)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
        )
        if (shown.isEmpty()) {
            Text(
                stringResource(R.string.msg_prompt_history_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp)
            )
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.prompt }) { entry ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onUse(entry.prompt)
                                onDismiss()
                            }
                            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.prompt, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            val screen = ownerLabel(entry.ownerId)?.let { stringResource(it) }
                            Text(
                                listOfNotNull(screen, dateFormat.format(Date(entry.time))).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            storage.remove(entry.prompt)
                            entries.removeAll { it.prompt == entry.prompt }
                        }) {
                            Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.button_prompt_history_remove))
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

/** A section of a MiniMax H3 prompt: its heading in the prompt and its label in the builder. */
private class H3Section(val heading: String, val labelRes: Int, val hintRes: Int, val minLines: Int = 2)

/** REF2VA (reference to video): the six sections, each heading on its own line, as MiniMax H3 reads them. */
private val REF_SECTIONS = listOf(
    H3Section("subject_definitions", R.string.label_h3_subjects, R.string.hint_h3_subjects),
    H3Section("summary", R.string.label_h3_summary, R.string.hint_h3_summary),
    H3Section("retention_analysis", R.string.label_h3_retention, R.string.hint_h3_retention),
    H3Section("detailed_description", R.string.label_h3_detail, R.string.hint_h3_detail, minLines = 5),
    H3Section("overall_soundscape", R.string.label_h3_soundscape, R.string.hint_h3_soundscape),
    H3Section("non_diegetic_music", R.string.label_h3_music, R.string.hint_h3_music)
)

/** Text, image or first/last frame to video: three sections, each heading followed by its text on the same line. */
private val BASE_SECTIONS = listOf(
    H3Section("integrated_multimodal_description", R.string.label_h3_description, R.string.hint_h3_description, minLines = 5),
    H3Section("overall_soundscape", R.string.label_h3_soundscape, R.string.hint_h3_soundscape),
    H3Section("non_diegetic_music", R.string.label_h3_music, R.string.hint_h3_music)
)

/** The first frame line of image to video: <Picture 1> (the source image) at the start of the video. */
private const val FIRST_FRAME_LINE =
    "For the target video, at 0.00 seconds into the target video, <Picture 1> (from [Shot 1]) is fully referenced."

/**
 * The sections of [prompt] when it's laid out as an H3 prompt ("heading:" then its text), by heading; empty when it
 * isn't, so the builder starts from scratch.
 */
private fun parseSections(prompt: String, sections: List<H3Section>): Map<String, String> {
    val headings = sections.map { it.heading }
    val pattern = Regex("(?m)^(${headings.joinToString("|")}):[ \\t]*")
    val matches = pattern.findAll(prompt).toList()
    return matches.mapIndexed { i, match ->
        val end = if (i + 1 < matches.size) matches[i + 1].range.first else prompt.length
        match.groupValues[1] to prompt.substring(match.range.last + 1, end).trim()
    }.toMap()
}

/** The prompt from the builder's fields, in MiniMax H3's layout; empty music is "N/A". */
private fun buildH3Prompt(reference: Boolean, values: Map<String, String>, firstFrame: Boolean): String {
    fun value(heading: String) = values[heading].orEmpty().trim().let {
        if (it.isEmpty() && heading == "non_diegetic_music") "N/A" else it
    }
    return if (reference) {
        REF_SECTIONS.joinToString("\n\n") { "${it.heading}:\n${value(it.heading)}" }
    } else {
        val body = BASE_SECTIONS.joinToString("\n\n") { "${it.heading}: ${value(it.heading)}" }
        if (firstFrame) "$FIRST_FRAME_LINE\n\n$body" else body
    }
}

/**
 * A form for MiniMax H3's structured prompt: Reference to Video's six sections, or the three of text and image to
 * video, put together in the layout the model was trained on. Opens on [prompt]'s sections when it's laid out that way.
 *
 * @param referenceMode Starts on the reference layout (Reference to Video), else the base one
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun H3PromptBuilderDialog(prompt: String, referenceMode: Boolean, onApply: (String) -> Unit, onDismiss: () -> Unit) {
    var reference by remember { mutableStateOf(referenceMode) }
    var firstFrame by remember { mutableStateOf(prompt.startsWith(FIRST_FRAME_LINE)) }
    val values = remember {
        mutableStateOf(parseSections(prompt, REF_SECTIONS) + parseSections(prompt, BASE_SECTIONS))
    }
    val sections = if (reference) REF_SECTIONS else BASE_SECTIONS

    ToolDialog(
        title = stringResource(R.string.title_h3_builder),
        onDismiss = onDismiss,
        actions = {
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {
                    onApply(buildH3Prompt(reference, values.value, firstFrame))
                    onDismiss()
                },
                modifier = Modifier.height(48.dp)
            ) { Text(stringResource(R.string.button_h3_builder_apply)) }
        }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                ToggleButton(
                    checked = reference,
                    onCheckedChange = { if (it) reference = true },
                    shapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
                ) { Text(stringResource(R.string.label_h3_mode_reference)) }
                ToggleButton(
                    checked = !reference,
                    onCheckedChange = { if (it) reference = false },
                    shapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
                ) { Text(stringResource(R.string.label_h3_mode_base)) }
            }
            Text(
                stringResource(if (reference) R.string.desc_h3_mode_reference else R.string.desc_h3_mode_base),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
            if (!reference) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.label_h3_first_frame), modifier = Modifier.weight(1f))
                    Switch(checked = firstFrame, onCheckedChange = { firstFrame = it })
                }
            }
            sections.forEach { section ->
                OutlinedTextField(
                    value = values.value[section.heading].orEmpty(),
                    onValueChange = { text -> values.value = values.value + (section.heading to text) },
                    label = { Text(stringResource(section.labelRes)) },
                    placeholder = { Text(stringResource(section.hintRes)) },
                    minLines = section.minLines,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 4.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
