package sh.hnet.comfychair.ui.components.generation

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.launch
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Finish
import sh.hnet.comfychair.model.NarratedScene
import sh.hnet.comfychair.model.StoryText
import sh.hnet.comfychair.ui.components.cards.CardSheetFrame
import sh.hnet.comfychair.util.Narrator
import sh.hnet.comfychair.util.TextWriter

/** Plays one sound at a time. */
private class Sound {
    private var player: MediaPlayer? = null

    fun play(context: Context, file: File) {
        stop()
        player = MediaPlayer.create(context, Uri.fromFile(file))?.apply { start() }
    }

    fun stop() {
        player?.release()
        player = null
    }
}

/**
 * The narrator of the film [id]: whose voice it is, and what they say over each scene.
 *
 * @param stories The film's scenes, with the words of the story they tell; a story of several chapters has each on its own
 */
@Composable
fun NarratorSheet(id: String, title: String, finish: Finish, stories: List<Pair<String, List<NarratedScene>>>, onChange: ((Finish) -> Finish) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scenes = remember(stories) { stories.flatMap { it.second } }
    var address by remember { mutableStateOf(Narrator.address(context)) }
    var asking by remember { mutableStateOf(address.isEmpty()) }
    var voices by remember { mutableStateOf<List<Narrator.Voice>?>(null) }
    var looking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }
    var choosing by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf<String?>(null) }
    val sound = remember { Sound() }
    DisposableEffect(Unit) { onDispose { sound.stop() } }

    fun look() {
        if (looking) return
        looking = true
        problem = null
        scope.launch {
            try {
                voices = Narrator.voices(context)
                asking = false
            } catch (e: Narrator.NoVoice) {
                problem = e.text
                asking = true
            }
            looking = false
        }
    }
    LaunchedEffect(Unit) { if (address.isNotEmpty()) look() }

    fun hear(text: String) {
        if (speaking != null) return
        speaking = text
        problem = null
        scope.launch {
            try {
                sound.play(context, Narrator.say(context, text, finish.voice))
            } catch (e: Narrator.NoVoice) {
                problem = e.text
            }
            speaking = null
        }
    }

    CardSheetFrame(stringResource(R.string.narrator_title), onDismiss) {
        Text(stringResource(R.string.narrator_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (asking) {
            OutlinedTextField(
                address, { address = it }, label = { Text(stringResource(R.string.narrator_address)) },
                supportingText = { Text(stringResource(R.string.narrator_address_hint)) }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            FilledTonalButton(onClick = {
                Narrator.setAddress(context, address)
                look()
            }, enabled = address.isNotBlank() && !looking, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.narrator_find)) }
        }
        if (looking) LinearProgressIndicator(Modifier.fillMaxWidth())
        problem?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        if (voices != null || finish.voice.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                FilledTonalButton(onClick = { if (voices == null) look() else choosing = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(finish.voiceName.ifEmpty { stringResource(R.string.narrator_choose) }, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }, modifier = Modifier.heightIn(max = 420.dp)) {
                    voices.orEmpty().forEach { voice ->
                        DropdownMenuItem(text = { Text(voice.name) }, onClick = {
                            choosing = false
                            onChange { it.copy(voice = voice.id, voiceName = voice.name) }
                        })
                    }
                }
            }
            if (finish.voice.isNotEmpty()) {
                val sample = stringResource(R.string.narrator_sample)
                Hear(speaking == sample, stringResource(R.string.narrator_hear), enabled = speaking == null) { hear(sample) }
                IconButton(onClick = { onChange { it.copy(voice = "", voiceName = "") } }) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.narrator_none)) }
            }
        }
        if (finish.voice.isNotEmpty()) {
            Loudness(stringResource(R.string.narrator_loud), finish.voiceLoud) { loud -> onChange { it.copy(voiceLoud = loud) } }
            val jobs by TextWriter.jobs.collectAsState()
            val mine = jobs.filter { it.key.startsWith(Narrator.key(id)) }
            if (mine.any { it.running }) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.narrator_writing), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { Narrator.stop(id) }) { Text(stringResource(R.string.story_stop)) }
            } else {
                mine.firstNotNullOfOrNull { it.error }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                val written = scenes.any { !finish.lines[it.key].isNullOrBlank() }
                FilledTonalButton(onClick = { Narrator.write(context, id, title, stories) }, enabled = scenes.any { it.room > 0 }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(if (written) R.string.narrator_write_again else R.string.narrator_write), modifier = Modifier.padding(start = 6.dp))
                }
            }
            scenes.forEachIndexed { i, scene ->
                val line = finish.lines[scene.key].orEmpty()
                val words = StoryText.words(line)
                Column {
                    Text(
                        "${i + 1}. " + scene.title.ifEmpty { scene.beats.firstOrNull() ?: scene.place }, style = MaterialTheme.typography.titleSmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 4.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            line, { new -> onChange { it.copy(lines = it.lines + (scene.key to new)) } },
                            placeholder = { Text(stringResource(R.string.narrator_silent)) },
                            isError = words > scene.room && (scene.room > 0 || scene.spoken > 0),
                            supportingText = {
                                Text(
                                    if (scene.room == 0) stringResource(if (scene.spoken > 0) R.string.narrator_no_room else R.string.narrator_short)
                                    else if (words > scene.room) stringResource(R.string.narrator_too_long, words, scene.room)
                                    else pluralStringResource(R.plurals.narrator_room, scene.room, scene.room)
                                )
                            },
                            maxLines = 6, modifier = Modifier.weight(1f)
                        )
                        if (line.isNotBlank()) Hear(speaking == line.trim(), stringResource(R.string.narrator_hear_line, i + 1), enabled = speaking == null) { hear(line.trim()) }
                    }
                }
            }
        }
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.tale_done)) }
    }
}

@Composable
private fun Hear(busy: Boolean, label: String, enabled: Boolean, onClick: () -> Unit) = IconButton(onClick = onClick, enabled = enabled) {
    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.PlayArrow, contentDescription = label)
}
