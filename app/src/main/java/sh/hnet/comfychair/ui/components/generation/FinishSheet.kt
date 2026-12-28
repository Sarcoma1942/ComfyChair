package sh.hnet.comfychair.ui.components.generation

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Finish
import sh.hnet.comfychair.model.NarratedScene
import sh.hnet.comfychair.storage.FinishStorage
import sh.hnet.comfychair.ui.components.cards.CardSheetFrame
import sh.hnet.comfychair.util.FilmFinisher
import sh.hnet.comfychair.util.Narrator

/**
 * The finishing touches of the film [id]: its title, credits, fades and music.
 *
 * @param name What the film is called, offered as its title
 * @param cast Who's in it and whom they play, offered as its credits
 * @param stories Its scenes for the narrator, see [NarratorSheet]
 * @param onSave Called when it's closed and something has changed
 */
@Composable
fun FinishSheet(id: String, name: String, cast: suspend () -> List<Pair<String, String?>>, stories: suspend () -> List<Pair<String, List<NarratedScene>>>, onSave: (Finish) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val storage = remember { FinishStorage(context) }
    var before by remember(id) { mutableStateOf(storage.of(id)) }
    var finish by remember(id) { mutableStateOf(before) }
    val people by produceState(emptyList<Pair<String, String?>>(), id) { value = cast() }

    val scenes by produceState(emptyList<Pair<String, List<NarratedScene>>>(), id) { value = stories() }
    var narrating by remember { mutableStateOf(false) }
    // The narrator's lines come in while this is open
    val changes by FinishStorage.changes.collectAsState()
    LaunchedEffect(changes) {
        val there = storage.of(id)
        if (there.lines == before.lines) return@LaunchedEffect
        finish = finish.copy(lines = finish.lines + there.lines.filter { (key, line) -> before.lines[key] != line })
        before = there
    }

    /** Another piece of music, or none; one brought here just now and not kept goes again. */
    fun setMusic(file: String?, called: String) {
        finish.music?.let { if (it != before.music) storage.discard(it) }
        finish = finish.copy(music = file, musicName = called)
    }

    fun done() {
        if (finish != before) {
            onSave(finish)
            Narrator.rehearse(context, finish)
        }
        onDismiss()
    }

    val pickMusic = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val called = withContext(Dispatchers.IO) { storage.nameOf(uri) }
            val file = withContext(Dispatchers.IO) {
                storage.bring(uri)?.let { brought ->
                    if (FilmFinisher.isMusic(File(File(context.filesDir, FinishStorage.DIR), brought))) brought else null.also { storage.discard(brought) }
                }
            }
            if (file == null) Toast.makeText(context, R.string.finish_music_bad, Toast.LENGTH_LONG).show()
            else setMusic(file, called)
        }
    }

    CardSheetFrame(stringResource(R.string.finish_title), onDismiss = ::done) {
        OutlinedTextField(
            finish.title, { finish = finish.copy(title = it) },
            label = { Text(stringResource(R.string.finish_opening)) },
            supportingText = { Text(stringResource(R.string.finish_opening_hint)) },
            maxLines = 4, modifier = Modifier.fillMaxWidth()
        )
        if (finish.title.isBlank() && name.isNotBlank()) AssistChip(onClick = { finish = finish.copy(title = name) }, label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) })
        OutlinedTextField(
            finish.credits, { finish = finish.copy(credits = it) },
            label = { Text(stringResource(R.string.finish_credits)) },
            supportingText = { Text(stringResource(R.string.finish_credits_hint)) },
            maxLines = 8, modifier = Modifier.fillMaxWidth()
        )
        if (finish.credits.isBlank() && people.isNotEmpty()) {
            val starring = stringResource(R.string.finish_starring)
            AssistChip(onClick = {
                val lines = people.map { (who, role) -> if (role == null) who else context.getString(R.string.finish_plays, who, role) }
                finish = finish.copy(credits = (listOf(starring) + lines).joinToString("\n"))
            }, label = { Text(stringResource(R.string.finish_cast)) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(R.string.finish_fades), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.finish_fades_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val fades = stringResource(R.string.finish_fades)
            Switch(checked = finish.fades, onCheckedChange = { finish = finish.copy(fades = it) }, modifier = Modifier.semantics { contentDescription = fades })
        }
        Column {
            Text(stringResource(R.string.finish_music), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.finish_music_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = { pickMusic.launch("audio/*") }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    if (finish.music == null) stringResource(R.string.finish_music_pick) else finish.musicName.ifBlank { stringResource(R.string.finish_music_other) },
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp)
                )
            }
            if (finish.music != null) IconButton(onClick = { setMusic(null, "") }) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.finish_music_none))
            }
        }
        if (finish.music != null) Loudness(stringResource(R.string.finish_music_loud), finish.musicLoud) { finish = finish.copy(musicLoud = it) }
        Column {
            Text(stringResource(R.string.narrator_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.narrator_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalButton(onClick = { narrating = true }, enabled = scenes.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
            val said = scenes.sumOf { (_, all) -> all.count { !finish.lines[it.key].isNullOrBlank() } }
            Text(
                if (finish.voice.isEmpty()) stringResource(R.string.narrator_add) else pluralStringResource(R.plurals.narrator_chosen, said, finish.voiceName, said),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp)
            )
        }
        if (finish.music != null || finish.voice.isNotEmpty()) Loudness(stringResource(R.string.finish_clips_loud), finish.clipsLoud) { finish = finish.copy(clipsLoud = it) }
        Button(onClick = ::done, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.tale_done)) }
    }
    if (narrating) NarratorSheet(id, name, finish, scenes, onChange = { finish = it(finish) }, onDismiss = { narrating = false })
}

@Composable
internal fun Loudness(label: String, value: Float, onChange: (Float) -> Unit) = Column {
    Text("$label: ${Math.round(value * 100)}%", style = MaterialTheme.typography.bodyMedium)
    Slider(value, onChange, modifier = Modifier.fillMaxWidth().semantics { contentDescription = label })
}
