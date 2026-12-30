package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.File
import org.json.JSONObject
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Polish
import sh.hnet.comfychair.util.TextWriter

/**
 * Under a description being typed: has the server's language model make a good one of it. The new words stand in the
 * field to be read and changed, and the user's own are one tap away until the sheet is closed.
 *
 * @param key What is being described, so its answer finds its way back
 * @param section The prompt section it's for, [Polish.PERSON] or [Polish.LOOK]
 * @param pictures What the person looks like, for the model to see
 * @param onName A name for it, from the model
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PolishWords(
    key: String,
    section: String,
    name: String,
    words: String,
    onWords: (String) -> Unit,
    modifier: Modifier = Modifier,
    pictures: List<File> = emptyList(),
    /** Something done to somebody else */
    aimed: Boolean = false,
    /** What the button says before anything is written */
    label: Int = R.string.polish_button,
    /** What the model is asked about the user's own words */
    question: (String) -> String = { Polish.question(section, name, it, seen = pictures.isNotEmpty(), aimed = aimed) },
    onName: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val jobKey = "polish:$key"
    val jobs by TextWriter.jobs.collectAsState()
    val job = jobs.firstOrNull { it.key == jobKey }
    // What the model wrote last, and the version that isn't in the field: the user's own, or the model's
    var written by remember(key) { mutableStateOf<String?>(null) }
    var other by remember(key) { mutableStateOf<String?>(null) }
    var own by remember(key) { mutableStateOf(true) }

    DisposableEffect(jobKey) {
        TextWriter.ensureLoaded(context)
        fun drop() = TextWriter.jobs.value.filter { it.key == jobKey }.forEach { TextWriter.cancel(it.id) }
        drop()
        // Nobody is left to read it
        onDispose { drop() }
    }
    LaunchedEffect(job?.answer) {
        if (job?.answer == null) return@LaunchedEffect
        val done = TextWriter.take(jobKey) ?: return@LaunchedEffect
        val asked = JSONObject(done.data)
        val answer = Polish.read(done.answer.orEmpty(), asked.optString("section"), asked.optString("rough"))
        if (answer == null) {
            TextWriter.failed(context, jobKey)
            return@LaunchedEffect
        }
        // Another go at the same words leaves the user's own where they are
        if (own || words != written) other = words
        written = answer.words
        own = false
        onWords(answer.words)
        if (answer.name.isNotEmpty()) onName(answer.name)
    }

    if (job != null && job.running) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = modifier) {
            CircularProgressIndicator(Modifier.padding(start = 8.dp).size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.polish_writing), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f, fill = false))
            IconButton(onClick = { TextWriter.cancel(job.id) }) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.details_stop))
            }
        }
        return
    }
    val again = !own && words == written
    Column(modifier) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(
                onClick = {
                    val rough = (if (again) other else null) ?: words
                    TextWriter.start(
                        context, jobKey, question(rough), pictures,
                        JSONObject().put("section", section).put("rough", rough).toString(), Polish.MAX_LENGTH, Polish.FOLDER
                    )
                },
                enabled = words.isNotBlank()
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (again) R.string.polish_again else label))
            }
            other?.let { version ->
                TextButton(onClick = {
                    other = words
                    if (!own) written = words
                    own = !own
                    onWords(version)
                }) { Text(stringResource(if (own) R.string.polish_new else R.string.polish_mine)) }
            }
        }
        job?.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth().padding(start = 8.dp))
        }
    }
}
