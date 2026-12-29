package sh.hnet.comfychair.ui.components.generation

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Calendar
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Night
import sh.hnet.comfychair.model.Story
import sh.hnet.comfychair.ui.components.LocalMediaViewer
import sh.hnet.comfychair.ui.components.cards.CardSheetFrame
import sh.hnet.comfychair.util.FilmJoiner
import sh.hnet.comfychair.util.FilmMaker
import sh.hnet.comfychair.util.StoryMaker
import sh.hnet.comfychair.util.Tonight

/** [night]'s time as the phone writes times. */
fun timeOf(context: Context, night: Night): String =
    DateFormat.getTimeFormat(context).format(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, night.hour); set(Calendar.MINUTE, night.minute) }.time)

/** The stories whose films are made at night, in their order, when it begins, and how it went. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TonightSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val mediaViewer = LocalMediaViewer.current
    val night by Tonight.night.collectAsState()
    val stories by StoryMaker.stories.collectAsState()
    // How far the films are changes with these
    val boards by FilmMaker.boards.collectAsState()
    val joining by FilmJoiner.current.collectAsState()
    var choosing by remember { mutableStateOf(false) }
    val lined = remember(night, stories, boards) { Tonight.stories(night) }
    val made = remember(stories, boards, joining) { StoryMaker.made().associateBy { it.story.id } }
    val time = timeOf(context, night)
    val planning = night.phase == Night.Phase.PLANNED || night.phase == Night.Phase.SET

    @Composable
    fun name(story: Story): String = story.title.ifBlank { story.text.trim().lineSequence().first().take(40).ifBlank { stringResource(R.string.tale_untitled) } }

    CardSheetFrame(stringResource(R.string.night_title), onDismiss) {
        Text(
            when (night.phase) {
                Night.Phase.PLANNED -> stringResource(R.string.night_hint)
                Night.Phase.SET -> stringResource(R.string.night_is_set, time)
                Night.Phase.SENDING -> stringResource(R.string.night_sending)
                Night.Phase.MAKING -> stringResource(R.string.night_making)
                Night.Phase.OVER -> remember(night, made) { Tonight.summary(context, night) }
            },
            style = MaterialTheme.typography.bodyMedium
        )
        if (night.going) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (lined.isEmpty()) Text(stringResource(R.string.night_none), style = MaterialTheme.typography.titleSmall)
        lined.forEachIndexed { i, story ->
            val its = StoryMaker.boards(story).map { b -> boards.firstOrNull { it.id == b.id } ?: b }
            val all = its.sumOf { it.scenes.size }
            val done = all - its.sumOf { it.toMake().size }
            val film = made[story.id]?.film
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(start = 12.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Text("${i + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(28.dp))
                Column(Modifier.weight(1f).heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
                    Text(name(story), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            !Tonight.canMake(story) -> stringResource(R.string.night_lay_out)
                            film != null -> stringResource(R.string.night_film_ready)
                            done == all -> stringResource(R.string.night_joining)
                            night.phase == Night.Phase.OVER -> stringResource(R.string.night_missing, done, all)
                            night.going && done == 0 && its.none { b -> b.scenes.any { it.running } } -> stringResource(R.string.night_waiting)
                            else -> stringResource(R.string.night_clips, done, all)
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (film != null) IconButton(onClick = { mediaViewer.openVideo(Uri.fromFile(film)) }) { Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.films_watch)) }
                if (planning) {
                    if (i > 0) IconButton(onClick = { Tonight.move(story.id, -1) }) { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = stringResource(R.string.night_up)) }
                    if (i < lined.lastIndex) IconButton(onClick = { Tonight.move(story.id, 1) }) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.night_down)) }
                    IconButton(onClick = { Tonight.remove(story.id) }) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.night_remove)) }
                }
            }
        }
        if (planning) {
            // Those that are only a name or a finished film aren't offered
            val others = stories.filter { s -> lined.none { it.id == s.id } && s.text.isNotBlank() && made[s.id]?.film == null }
            if (others.isNotEmpty()) Text(stringResource(R.string.night_add), style = MaterialTheme.typography.titleSmall)
            others.forEach { story ->
                val can = Tonight.canMake(story)
                Row(
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                        if (can) Tonight.add(story.id) else {
                            StoryMaker.show(story.id)
                            onDismiss()
                        }
                    }.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.alpha(if (can) 1f else 0.4f))
                    Column {
                        Text(name(story), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alpha(if (can) 1f else 0.6f))
                        if (!can) Text(stringResource(R.string.night_lay_out), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.night_time), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { choosing = true }) { Text(time, style = MaterialTheme.typography.titleLarge) }
            }
            MayRun()
        }
        when (night.phase) {
            Night.Phase.PLANNED -> {
                val any = lined.any(Tonight::canMake)
                Button(onClick = Tonight::set, enabled = any, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Icon(Icons.Rounded.Bedtime, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.night_set, time), modifier = Modifier.padding(start = 8.dp))
                }
                if (any) TextButton(onClick = Tonight::startNow, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.night_now)) }
            }
            Night.Phase.SET -> OutlinedButton(onClick = Tonight::cancel, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.night_cancel)) }
            Night.Phase.SENDING, Night.Phase.MAKING -> OutlinedButton(onClick = Tonight::cancel, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.night_stop)) }
            Night.Phase.OVER -> Button(onClick = Tonight::clear, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.night_again)) }
        }
    }
    if (choosing) {
        val picked = rememberTimePickerState(night.hour, night.minute, DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { choosing = false },
            confirmButton = {
                TextButton(onClick = {
                    choosing = false
                    Tonight.setTime(picked.hour, picked.minute)
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(android.R.string.cancel)) } },
            text = { TimePicker(picked) }
        )
    }
}

/** Asks that the phone doesn't put the app to sleep at night, where it might. */
@SuppressLint("BatteryLife")
@Composable
private fun MayRun() {
    val context = LocalContext.current
    fun may() = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    var may by remember { mutableStateOf(may()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { may = may() }
    if (may) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.night_battery), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = {
            runCatching { ask.launch(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))) }
        }) { Text(stringResource(R.string.night_battery_allow)) }
    }
}
