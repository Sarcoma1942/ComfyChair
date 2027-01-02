package sh.hnet.comfychair.ui.components.cards

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Telling

@StringRes
fun tellingLabel(telling: Telling): Int = when (telling) {
    Telling.SHORT -> R.string.telling_short
    Telling.FULL -> R.string.telling_full
    Telling.LONG -> R.string.telling_long
    Telling.CLOSE_UP -> R.string.telling_close
}

/**
 * How much the vision model writes.
 *
 * @param closeUp Whether one thing seen from very near is a choice too
 * @param said The user's own words say it already, and those are followed
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TellingChoice(telling: Telling, enabled: Boolean, said: Boolean = false, closeUp: Boolean = false, @StringRes title: Int = R.string.telling_title, onChange: (Telling) -> Unit) {
    Column {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Telling.entries.filter { closeUp || it != Telling.CLOSE_UP }.forEach { choice ->
                FilterChip(selected = !said && telling == choice, enabled = enabled && !said, onClick = { onChange(choice) }, label = { Text(stringResource(tellingLabel(choice))) })
            }
        }
        Text(
            stringResource(when {
                said -> R.string.telling_said
                telling == Telling.SHORT -> R.string.telling_short_hint
                telling == Telling.FULL -> R.string.telling_full_hint
                telling == Telling.CLOSE_UP -> R.string.telling_close_hint
                else -> R.string.telling_long_hint
            }),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
