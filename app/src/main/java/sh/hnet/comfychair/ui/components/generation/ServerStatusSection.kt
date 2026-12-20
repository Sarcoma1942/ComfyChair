package sh.hnet.comfychair.ui.components.generation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import sh.hnet.comfychair.R
import sh.hnet.comfychair.connection.ConnectionManager
import sh.hnet.comfychair.ui.components.shared.TooltipIconButton
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.ServerStatus

/**
 * The server machine at the top of the queue sheet: GPU memory in use, the models llama-swap has loaded (each can be
 * unloaded, or all at once), and ComfyUI's own buttons: wake it, or free its memory.
 */
@Composable
fun ServerStatusSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = ConnectionManager.clientOrNull ?: return
    var refresh by remember { mutableIntStateOf(0) }
    var wake by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf<ServerStatus.Snapshot?>(null) }
    var editing by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        busy = true
        snapshot = ServerStatus.snapshot(context, client, wake)
        wake = false
        busy = false
    }

    fun act(block: suspend () -> Boolean) {
        scope.launch {
            busy = true
            if (!block()) AppErrors.report(context, R.string.error_server_action)
            refresh++
        }
    }

    if (editing) {
        var address by remember { mutableStateOf(snapshot?.swapAddress.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.server_swap_address_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.server_swap_address_hint), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        singleLine = true,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    ServerStatus.setSwapAddress(context, address)
                    editing = false
                    refresh++
                }) { Text(stringResource(R.string.server_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(android.R.string.cancel)) } }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.server_status_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TooltipIconButton(ImageVector.vectorResource(R.drawable.ic_refresh), stringResource(R.string.server_refresh), { refresh++ })
        }
        val s = snapshot
        if (s == null || busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        if (s != null) {
            // GPU memory
            val gpu = s.gpu
            if (gpu != null) {
                val gb = { b: Long -> "%.1f".format(b / 1073741824.0) }
                Text(
                    stringResource(R.string.server_gpu_memory, gpu.name, gb(gpu.usedBytes), gb(gpu.totalBytes)),
                    style = MaterialTheme.typography.bodyMedium
                )
                LinearProgressIndicator(
                    progress = { (gpu.usedBytes.toFloat() / gpu.totalBytes).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    stringResource(if (s.comfyAwake) R.string.server_gpu_unknown else R.string.server_comfy_asleep),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(onClick = { wake = true; refresh++ }, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.server_wake_comfy), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    onClick = {
                        act {
                            kotlinx.coroutines.suspendCancellableCoroutine { c ->
                                client.freeMemory(false) { ok -> if (c.isActive) c.resumeWith(Result.success(ok)) }
                            }
                        }
                    },
                    enabled = !busy && s.comfyAwake,
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.server_free_comfy), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }

            // llama-swap
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.server_loaded_models), style = MaterialTheme.typography.titleSmall)
                    Text(s.swapAddress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TooltipIconButton(ImageVector.vectorResource(R.drawable.ic_edit), stringResource(R.string.server_swap_address_title), { editing = true })
            }
            val models = s.models
            when {
                models == null -> Text(
                    stringResource(R.string.server_swap_unreachable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                models.isEmpty() -> Text(
                    stringResource(R.string.server_nothing_loaded),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> {
                    models.forEach { model ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(model.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(model.state, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { act { ServerStatus.unload(context, client, model.id) } }, enabled = !busy) {
                                Text(stringResource(R.string.server_unload))
                            }
                        }
                    }
                    FilledTonalButton(
                        onClick = { act { ServerStatus.unload(context, client, null) } },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.server_unload_all)) }
                }
            }
        }
    }
}
