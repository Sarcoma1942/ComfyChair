package sh.hnet.comfychair.ui.components.generation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.storage.AppSettings
import sh.hnet.comfychair.util.MediaProcessor

/** Upscale / smooth a finished picture or clip: what to do, and for a clip whether it goes on to a film when done. */
@Composable
fun ProcessDialog(isVideo: Boolean, onDismiss: () -> Unit, onConfirm: (MediaProcessor.Op, Boolean) -> Unit) {
    val options = if (isVideo) listOf(
        MediaProcessor.Op.UPSCALE_2X to R.string.process_upscale_2x,
        MediaProcessor.Op.SMOOTH to R.string.process_smooth,
        MediaProcessor.Op.UPSCALE_2X_SMOOTH to R.string.process_upscale_smooth
    ) else listOf(
        MediaProcessor.Op.UPSCALE_2X to R.string.process_upscale_2x,
        MediaProcessor.Op.UPSCALE_4X to R.string.process_upscale_4x
    )
    var op by remember { mutableStateOf(options.first().first) }
    var toFilm by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.button_process)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (option, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { op = option }
                    ) {
                        RadioButton(selected = op == option, onClick = { op = option })
                        Text(stringResource(label))
                    }
                }
                if (isVideo) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clickable { toFilm = !toFilm }
                    ) {
                        Checkbox(checked = toFilm, onCheckedChange = { toFilm = it })
                        Text(stringResource(R.string.process_to_film))
                    }
                }
                Text(
                    stringResource(R.string.process_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
                if (isVideo) {
                    val context = LocalContext.current
                    // The same switch as in Settings > Generation; it counts at once, whatever becomes of this clip
                    var every by remember { mutableStateOf(AppSettings.isSmoothEveryClip(context)) }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().toggleable(every, role = Role.Switch) {
                            AppSettings.setSmoothEveryClip(context, it)
                            every = it
                        }
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.label_smooth_every_clip))
                            Text(
                                stringResource(R.string.desc_smooth_every_clip),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = every, onCheckedChange = null)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(op, toFilm) }) { Text(stringResource(R.string.process_start)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } }
    )
}
