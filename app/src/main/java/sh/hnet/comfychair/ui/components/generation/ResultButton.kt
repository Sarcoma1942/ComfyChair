package sh.hnet.comfychair.ui.components.generation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.ui.components.StackButton

/**
 * Beside Generate, as the last shot beside a camera's shutter: to the result with its picture (a turning ring while
 * it's being made), and from there back to what it's made from. Always there, so it's never looked for.
 *
 * @param backLabel What the result is made from, to go back to
 */
@Composable
fun ResultButton(
    showSource: Boolean,
    onShowSourceChange: (Boolean) -> Unit,
    resultThumb: ImageBitmap?,
    resultPending: Boolean,
    backLabel: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    val place = modifier.size(56.dp).clip(shape)
    val label = stringResource(R.string.label_pip_result)
    if (!showSource) {
        StackButton(
            Icons.Rounded.Style, backLabel, onClick = { onShowSourceChange(true) },
            modifier = place.background(MaterialTheme.colorScheme.secondaryContainer), tint = MaterialTheme.colorScheme.onSecondaryContainer
        )
        return
    }
    if (resultThumb == null && !resultPending) {
        // Nothing made yet
        StackButton(
            Icons.Rounded.Movie, label, onClick = { onShowSourceChange(false) },
            modifier = place.background(MaterialTheme.colorScheme.surfaceContainerHigh)
        )
        return
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = place
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(2.dp, MaterialTheme.colorScheme.primary, shape)
            .clickable(role = Role.Button) { onShowSourceChange(false) }
    ) {
        if (resultThumb != null) Image(resultThumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (resultPending) CircularProgressIndicator(Modifier.padding(bottom = 12.dp).size(24.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (resultThumb != null) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(if (resultThumb != null) Color.Black.copy(alpha = 0.55f) else Color.Transparent)
        )
    }
}
