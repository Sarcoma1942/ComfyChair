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
import sh.hnet.comfychair.util.SharpVideo

/** How strongly videos are sharpened: minus, the amount (+1 to +10), plus. In the player and in the settings. */
@Composable
fun SharpenAmount(amount: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, buttonSize: Dp = 40.dp) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = { onChange(amount - 1) },
            enabled = enabled && amount > SharpVideo.AMOUNTS.first,
            modifier = Modifier.size(buttonSize)
        ) {
            Icon(ImageVector.vectorResource(R.drawable.ic_remove), stringResource(R.string.video_sharpen_less), Modifier.size(20.dp))
        }
        Text(
            "+$amount",
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            textAlign = TextAlign.Center,
            maxLines = 1,
            // As wide as +10, so the buttons stay under the thumb
            modifier = Modifier.widthIn(min = 28.dp)
        )
        IconButton(
            onClick = { onChange(amount + 1) },
            enabled = enabled && amount < SharpVideo.AMOUNTS.last,
            modifier = Modifier.size(buttonSize)
        ) {
            Icon(ImageVector.vectorResource(R.drawable.ic_add), stringResource(R.string.video_sharpen_more), Modifier.size(20.dp))
        }
    }
}
