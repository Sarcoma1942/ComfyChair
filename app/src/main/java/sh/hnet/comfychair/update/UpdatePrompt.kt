package sh.hnet.comfychair.update

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import sh.hnet.comfychair.R

/**
 * Checks for a newer modded build once when the app starts and, when there is one, offers it: Update downloads the
 * APK and opens the system installer; Later asks again next start; Skip stays quiet until a newer build.
 */
@Composable
fun UpdatePrompt() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var update by remember { mutableStateOf<AppUpdater.Update?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(-1f) }

    LaunchedEffect(Unit) { update = AppUpdater.check(context) }

    val shown = update ?: return
    AlertDialog(
        onDismissRequest = { if (!downloading) update = null },
        title = { Text(stringResource(R.string.update_title, shown.build)) },
        text = {
            Column {
                if (downloading) {
                    Text(stringResource(R.string.update_downloading))
                    Spacer(Modifier.height(12.dp))
                    if (progress >= 0f) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                } else {
                    Text(stringResource(R.string.update_body))
                    if (shown.notes.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            shown.notes,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !downloading,
                onClick = {
                    if (!AppUpdater.canInstall(context)) {
                        Toast.makeText(context, R.string.update_allow_install, Toast.LENGTH_LONG).show()
                        AppUpdater.openInstallPermission(context)
                    } else {
                    downloading = true
                    progress = -1f
                    scope.launch {
                        val apk = AppUpdater.download(context, shown) { value -> progress = value }
                        downloading = false
                        if (apk == null) {
                            Toast.makeText(context, R.string.update_failed, Toast.LENGTH_LONG).show()
                        } else {
                            update = null
                            AppUpdater.install(context, apk)
                        }
                    }
                    }
                }
            ) { Text(stringResource(R.string.update_button)) }
        },
        dismissButton = {
            if (!downloading) {
                Column {
                    TextButton(onClick = { update = null }) { Text(stringResource(R.string.update_later)) }
                    TextButton(onClick = {
                        AppUpdater.skip(context, shown.build)
                        update = null
                    }) { Text(stringResource(R.string.update_skip)) }
                }
            }
        }
    )
}
