package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.CheckKind
import sh.hnet.comfychair.model.CheckPoint
import sh.hnet.comfychair.model.ClipCheck
import sh.hnet.comfychair.ui.components.generation.rememberClipFrame
import sh.hnet.comfychair.util.ClipChecker

/** The sign of a clip that's worth a look. */
internal val CheckAmber = Color(0xFFFFB300)

/** A clip in the check sheet, called [label]; [again] tells whether it can be made once more. */
class CheckedClip(val clip: ClipChecker.Clip, val label: String, val again: Boolean)

/** Making clips once more: [count] tells how many are made when those are chosen. */
class CheckAgain(val enabled: Boolean, val count: (Set<String>) -> Int, val make: (Set<String>) -> Unit)

/**
 * What the model that watches videos has found in a film's clips: those that seem to have gone wrong, with why, to play,
 * to call fine or to make again.
 *
 * @param several Makes the ticked clips again, all at once; null when each has a button of its own, which calls [onOne]
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmCheckSheet(clips: List<CheckedClip>, onDismiss: () -> Unit, several: CheckAgain? = null, onOne: (String) -> Unit = {}) {
    val context = LocalContext.current
    remember { ClipChecker.ensureLoaded(context) }
    val checks by ClipChecker.checks.collectAsState()
    val automatic by ClipChecker.automatic.collectAsState()
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    var playing by remember { mutableStateOf<String?>(null) }

    val flagged = clips.filter { checks[it.clip.key]?.flagged == true }
    val busy = clips.count { checks[it.clip.key]?.busy == true }
    val checked = clips.count { checks[it.clip.key]?.done == true }
    val unchecked = clips.filter { clip -> checks[clip.clip.key].let { it == null || it.failed } }
    val failed = unchecked.count { checks[it.clip.key]?.failed == true }
    val ticked = chosen.filterTo(HashSet()) { key -> flagged.any { it.clip.key == key && it.again } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.check_title), style = MaterialTheme.typography.titleLarge)
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "summary") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        when {
                            flagged.isNotEmpty() -> Text(pluralStringResource(R.plurals.check_flagged, checked, flagged.size, checked), style = MaterialTheme.typography.titleMedium)
                            checked > 0 -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(pluralStringResource(R.plurals.check_all_good, checked, checked), style = MaterialTheme.typography.titleMedium)
                            }
                            busy == 0 -> Text(stringResource(R.string.check_intro), style = MaterialTheme.typography.bodyMedium)
                        }
                        if (checked > 0) Text(stringResource(R.string.check_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(flagged, key = { it.clip.key }) { item ->
                    val key = item.clip.key
                    FlaggedClip(
                        item, checks.getValue(key).wrong, playing = playing == key, ticked = if (several != null && item.again) key in ticked else null,
                        onPlay = { playing = if (playing == key) null else key },
                        onTick = { chosen = if (it) chosen + key else chosen - key },
                        onFine = { ClipChecker.fine(key) },
                        onOne = if (several == null && item.again) ({ onOne(key) }) else null
                    )
                }
            }
            if (busy > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Text(pluralStringResource(R.plurals.check_busy, busy, busy), style = MaterialTheme.typography.bodyMedium)
            }
            if (failed > 0) Text(pluralStringResource(R.plurals.check_failed, failed, failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (unchecked.isNotEmpty()) FilledTonalButton(onClick = { ClipChecker.check(unchecked.map { it.clip }) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(pluralStringResource(R.plurals.check_these, unchecked.size, unchecked.size), modifier = Modifier.padding(start = 8.dp))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(automatic, role = Role.Switch, onValueChange = ClipChecker::setAutomatic)
            ) {
                Text(stringResource(R.string.check_automatic), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
                Switch(checked = automatic, onCheckedChange = null)
            }
            if (several != null && flagged.any { it.again }) {
                val count = if (ticked.isEmpty()) 0 else several.count(ticked)
                // Those that carry on from them start from another moment now
                if (count > ticked.size) Text(stringResource(R.string.check_more), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(
                    onClick = {
                        several.make(ticked)
                        onDismiss()
                    },
                    enabled = several.enabled && ticked.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(
                        if (count == 0) stringResource(R.string.check_tick) else pluralStringResource(R.plurals.check_again, count, count),
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FlaggedClip(
    item: CheckedClip, wrong: List<CheckPoint>, playing: Boolean, ticked: Boolean?,
    onPlay: () -> Unit, onTick: (Boolean) -> Unit, onFine: () -> Unit, onOne: (() -> Unit)?
) {
    val frame = rememberClipFrame(item.clip.file)
    val play = stringResource(R.string.check_play, item.label)
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Upright clips are narrower than the sheet
        if (playing) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.heightIn(max = 280.dp).aspectRatio(frame?.let { it.width / it.height.toFloat() } ?: 1.5f, matchHeightConstraintsFirst = true)
                    .clip(shape).background(Color.Black).semantics { contentDescription = play }.clickable(onClick = onPlay)
            ) { LoopingClip(item.clip.file, sound = true, modifier = Modifier.fillMaxSize()) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!playing) Box(
                Modifier.size(104.dp, 72.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .semantics { contentDescription = play }.clickable(onClick = onPlay)
            ) {
                if (frame != null) Image(frame, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Icon(
                    Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White,
                    modifier = Modifier.align(Alignment.Center).size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.label, style = MaterialTheme.typography.titleSmall)
                wrong.forEach { point ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = CheckAmber, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                        Column {
                            Text(wrongTitle(point), style = MaterialTheme.typography.bodyMedium)
                            if (point.seen.isNotEmpty()) Text(point.seen, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            if (ticked != null) Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).clip(shape).toggleable(ticked, role = Role.Checkbox, onValueChange = onTick).heightIn(min = 48.dp)
            ) {
                Checkbox(checked = ticked, onCheckedChange = null, modifier = Modifier.padding(horizontal = 8.dp))
                Text(stringResource(R.string.films_make_again), style = MaterialTheme.typography.labelLarge)
            } else if (onOne != null) Box(Modifier.weight(1f)) { FilledTonalButton(onClick = onOne) { Text(stringResource(R.string.films_make_again)) } }
            else Box(Modifier.weight(1f))
            TextButton(onClick = onFine, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.check_fine)) }
        }
    }
}

/** What's wrong, in a few words. */
@Composable
private fun wrongTitle(point: CheckPoint): String = when (point.kind) {
    CheckKind.PERSON -> stringResource(R.string.check_person, point.name)
    CheckKind.CLOTHES -> stringResource(R.string.check_clothes, point.name)
    CheckKind.ACTION -> stringResource(R.string.check_action, point.name)
    CheckKind.PLACE -> stringResource(R.string.check_place, point.name)
    CheckKind.PERIOD -> stringResource(R.string.check_period, point.name)
    CheckKind.STYLE -> stringResource(R.string.check_style, point.name)
    CheckKind.BODIES -> stringResource(R.string.check_bodies)
    CheckKind.CUTS -> stringResource(R.string.check_cuts)
}

/** How the checks of a film stand, in a few words; null when there's nothing to say. */
@Composable
internal fun checkLine(checks: List<ClipCheck>): String? {
    val flagged = checks.count { it.flagged }
    val done = checks.count { it.done }
    val busy = checks.count { it.busy }
    return when {
        flagged > 0 -> pluralStringResource(R.plurals.check_flagged, done, flagged, done)
        busy > 0 -> pluralStringResource(R.plurals.check_busy, busy, busy)
        else -> null
    }
}
