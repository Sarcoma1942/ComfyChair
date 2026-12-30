package sh.hnet.comfychair.ui.components.generation

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.ui.components.DockButton

/** What the queue's button shows. */
sealed interface QueueChipState {
    data object Offline : QueueChipState
    data object Connecting : QueueChipState
    /** @param own Jobs of this app still waiting or running; @param others Jobs of other clients */
    data class Counts(val own: Int, val others: Int) : QueueChipState
}

/**
 * The queue at the end of the dock's tabs: an icon, with how many jobs are waiting or running once there are any (in a
 * quieter colour when they're all other clients'). Offline and connecting have icons of their own.
 *
 * @param onClick Opens the queue; null while there is nothing to open
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun QueueButton(state: QueueChipState, onClick: (() -> Unit)? = null) {
    DockButton(queueDescription(state), onClick, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        val ink = MaterialTheme.colorScheme.onSurfaceVariant
        when (state) {
            QueueChipState.Offline -> Icon(ImageVector.vectorResource(R.drawable.ic_cloud_off), contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
            QueueChipState.Connecting -> LoadingIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            is QueueChipState.Counts -> BadgedBox(
                badge = {
                    val count = state.own + state.others
                    val mine = state.own > 0
                    if (count > 0) Badge(
                        containerColor = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer
                    ) { Text(if (count > 99) "99+" else count.toString(), modifier = Modifier.clearAndSetSemantics { }) }
                }
            ) { Icon(ImageVector.vectorResource(R.drawable.ic_queue), contentDescription = null, tint = ink, modifier = Modifier.size(24.dp)) }
        }
    }
}

@Composable
private fun queueDescription(state: QueueChipState): String = when (state) {
    QueueChipState.Offline -> stringResource(R.string.label_offline)
    QueueChipState.Connecting -> stringResource(R.string.button_connecting)
    is QueueChipState.Counts -> if (state.own == 0 && state.others == 0) {
        stringResource(R.string.content_description_queue_empty)
    } else {
        val parts = listOfNotNull(
            if (state.own > 0) pluralStringResource(R.plurals.label_queue_own_jobs, state.own, state.own) else null,
            if (state.others > 0) pluralStringResource(R.plurals.label_queue_other_jobs, state.others, state.others) else null
        )
        stringResource(R.string.content_description_queue, parts.joinToString(", "))
    }
}
