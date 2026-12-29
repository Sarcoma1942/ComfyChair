package sh.hnet.comfychair.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import sh.hnet.comfychair.R
import sh.hnet.comfychair.util.SharpCopy
import sh.hnet.comfychair.util.SharpLook
import sh.hnet.comfychair.util.SharpVideo

/**
 * The player's controls for how videos are sharpened: how strongly, cleaned up, colour, grain, and a copy that keeps it.
 *
 * @param onCopy Make the copy, to save or (true) to share
 */
@Composable
fun LookControls(look: SharpLook, enabled: Boolean, onChange: (SharpLook) -> Unit, onCopy: (share: Boolean) -> Unit, modifier: Modifier = Modifier) {
    val copying by SharpCopy.progress.collectAsState()
    Column(modifier.fillMaxWidth().padding(start = 8.dp)) {
        PaceLine()
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = { onCopy(false) }, enabled = enabled && copying == null, modifier = Modifier.weight(1f)) {
                Icon(ImageVector.vectorResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    copying?.let { stringResource(R.string.video_sharp_copy_making, (it * 100).toInt()) } ?: stringResource(R.string.video_sharp_copy),
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            IconButton(onClick = { onCopy(true) }, enabled = enabled && copying == null) {
                Icon(ImageVector.vectorResource(R.drawable.ic_share), contentDescription = stringResource(R.string.video_sharp_copy_share))
            }
        }
        val grain = stringResource(R.string.label_film_grain)
        LookRow(grain) { LookAmount(grain, look.grain, SharpVideo.EXTRAS, { onChange(look.copy(grain = it)) }, enabled = enabled) }
        val colour = stringResource(R.string.label_colour_pop)
        LookRow(colour) { LookAmount(colour, look.colour, SharpVideo.EXTRAS, { onChange(look.copy(colour = it)) }, enabled = enabled) }
        val cleanUp = stringResource(R.string.label_clean_up)
        LookRow(cleanUp) {
            Switch(checked = look.cleanUp, onCheckedChange = { onChange(look.copy(cleanUp = it)) }, enabled = enabled, modifier = Modifier.semantics { contentDescription = cleanUp })
        }
        val sharpen = stringResource(R.string.video_sharpen)
        LookRow(sharpen) { LookAmount(sharpen, look.amount, SharpVideo.AMOUNTS, { onChange(look.copy(amount = it)) }, enabled = enabled) }
    }
}

@Composable
private fun LookRow(label: String, control: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(end = 8.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        control()
    }
}

/** How long the phone takes for each picture, and whether it had to make do with less. */
@Composable
private fun PaceLine() {
    var ms by remember { mutableStateOf(SharpVideo.pace.ms) }
    var eased by remember { mutableStateOf(SharpVideo.pace.eased) }
    LaunchedEffect(Unit) {
        while (true) {
            ms = SharpVideo.pace.ms
            eased = SharpVideo.pace.eased
            delay(1000)
        }
    }
    val time = ms?.let { stringResource(R.string.video_pace, "%.1f".format(it)) }
    val lighter = if (eased) stringResource(R.string.video_pace_eased) else null
    Text(
        listOfNotNull(time, lighter).joinToString(" ").ifEmpty { stringResource(R.string.video_pace_unknown) },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, end = 8.dp)
    )
}
