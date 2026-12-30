package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.util.SceneWriter
import sh.hnet.comfychair.util.TextWriter
import sh.hnet.comfychair.viewmodel.ReferenceToVideoUiState
import sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel

/** Says that the scene shown is being written out in full before it's made, and stops it. */
@Composable
fun WritingFirst(owner: String, work: SceneWriter.Work, modifier: Modifier = Modifier) = Row(
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = modifier
) {
    CircularProgressIndicator(Modifier.padding(start = 8.dp).size(20.dp), strokeWidth = 2.dp)
    Text(writingFirst(work), style = MaterialTheme.typography.labelLarge, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
    IconButton(onClick = { SceneWriter.stop(owner) }) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.details_stop)) }
}

/** How far the writing is, in words. */
@Composable
fun writingFirst(work: SceneWriter.Work): String =
    if (work.all == 1) stringResource(R.string.details_writing) else stringResource(R.string.full_writing_of, (work.done + 1).coerceAtMost(work.all), work.all)

/** Whether scenes are written out in full before they're made, and the one shown written now, or anew. */
@Composable
fun WriteFirst(state: ReferenceToVideoUiState, viewModel: ReferenceToVideoViewModel, onStart: () -> Unit) {
    val automatic by SceneWriter.automatic.collectAsState()
    val written by SceneWriter.written.collectAsState()
    val ask = remember(state, automatic) { viewModel.toWrite(state) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(automatic, role = Role.Switch, onValueChange = SceneWriter::setAutomatic)
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.full_automatic), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.full_automatic_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = automatic, onCheckedChange = null)
    }
    if (ask != null) FilledTonalButton(onClick = {
        SceneWriter.forget(ask)
        viewModel.writeFirst(listOf(state)) {}
        onStart()
    }) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (ask.key in written) R.string.full_again else R.string.full_now))
    }
}

/** Has the scene written out in full by the server's language model, and shows how that's going. */
@Composable
fun DetailsButton(
    state: ReferenceToVideoUiState,
    viewModel: ReferenceToVideoViewModel,
    modifier: Modifier = Modifier,
    padding: PaddingValues = ButtonDefaults.ContentPadding,
    onStart: () -> Unit = {}
) {
    val jobs by TextWriter.jobs.collectAsState()
    val job = jobs.firstOrNull { it.key == viewModel.detailsKey(state) }
    if (job != null && job.running) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = modifier) {
            CircularProgressIndicator(Modifier.padding(start = 8.dp).size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.details_writing), style = MaterialTheme.typography.labelLarge, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
            IconButton(onClick = { TextWriter.cancel(job.id) }) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.details_stop))
            }
        }
        return
    }
    Column(modifier) {
        FilledTonalButton(onClick = {
            viewModel.fillInDetails()
            onStart()
        }, contentPadding = padding) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.details_fill))
        }
        job?.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth().padding(start = 8.dp))
        }
    }
}
