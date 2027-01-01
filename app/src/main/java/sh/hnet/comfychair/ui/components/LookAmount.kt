package sh.hnet.comfychair.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R

/**
 * How much of something videos get while they play: minus, the amount (up to +10), plus. In the player and in the
 * settings.
 *
 * @param label What it's an amount of, for the buttons to say
 * @param shown How the amount is written
 */
@Composable
fun LookAmount(
    label: String,
    amount: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    buttonSize: Dp = 40.dp,
    shown: String = if (amount == 0) "0" else "+$amount"
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = { onChange(amount - 1) },
            enabled = enabled && amount > range.first,
            modifier = Modifier.size(buttonSize)
        ) {
            Icon(ImageVector.vectorResource(R.drawable.ic_remove), stringResource(R.string.video_look_less, label), Modifier.size(20.dp))
        }
        Text(
            shown,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            textAlign = TextAlign.Center,
            maxLines = 1,
            // As wide as +10, so the buttons stay under the thumb
            modifier = Modifier.widthIn(min = 28.dp)
        )
        IconButton(
            onClick = { onChange(amount + 1) },
            enabled = enabled && amount < range.last,
            modifier = Modifier.size(buttonSize)
        ) {
            Icon(ImageVector.vectorResource(R.drawable.ic_add), stringResource(R.string.video_look_more, label), Modifier.size(20.dp))
        }
    }
}
