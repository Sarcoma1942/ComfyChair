package sh.hnet.comfychair.ui.components.generation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R

/**
 * The way between a screen's result and what it's made from, in the bar above them so it lies on neither: to the
 * result with its picture (or a turning ring while there's none yet), and back.
 *
 * @param backLabel What the result is made from, to go back to
 */
@Composable
fun SourceResultPill(
    showSource: Boolean,
    onShowSourceChange: (Boolean) -> Unit,
    resultThumb: ImageBitmap?,
    resultPending: Boolean,
    backLabel: String,
    modifier: Modifier = Modifier
) {
    if (showSource && resultThumb == null && !resultPending) return
    val ink = MaterialTheme.colorScheme.onSecondaryContainer
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .clickable(role = Role.Button) { onShowSourceChange(!showSource) }
            .padding(start = 5.dp, end = 14.dp)
    ) {
        when {
            !showSource -> Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = ink, modifier = Modifier.padding(start = 5.dp).size(20.dp))
            resultThumb != null -> Image(resultThumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(30.dp).clip(CircleShape))
            else -> CircularProgressIndicator(Modifier.padding(start = 5.dp).size(20.dp), color = ink, strokeWidth = 2.dp)
        }
        Text(
            if (showSource) stringResource(R.string.label_pip_result) else backLabel,
            style = MaterialTheme.typography.labelLarge,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp).widthIn(max = 96.dp)
        )
    }
}
