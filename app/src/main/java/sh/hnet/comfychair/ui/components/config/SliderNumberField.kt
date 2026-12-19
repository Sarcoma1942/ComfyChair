package sh.hnet.comfychair.ui.components.config

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt
import sh.hnet.comfychair.R

/**
 * A number chosen on a slider over [range], in steps of 0.01, its value shown beside the label. [mark], when given, is
 * the recommended value: a button puts the slider back on it.
 */
@Composable
fun SliderNumberField(
    label: String,
    value: String,
    range: ClosedFloatingPointRange<Float>,
    mark: Float?,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val current = (value.toFloatOrNull() ?: mark ?: range.start).coerceIn(range.start, range.endInclusive)
    // One stop per hundredth between the ends
    val steps = (((range.endInclusive - range.start) * 100).roundToInt() - 1).coerceAtLeast(0)
    fun format(v: Float) = String.format(Locale.US, "%.2f", v)

    Column(modifier.padding(horizontal = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(format(current), style = MaterialTheme.typography.titleMedium)
        }
        Slider(
            value = current,
            onValueChange = { onValueChange(format((it * 100).roundToInt() / 100f)) },
            valueRange = range,
            steps = steps,
            modifier = Modifier.fillMaxWidth()
        )
        if (mark != null) {
            TextButton(onClick = { onValueChange(format(mark)) }) {
                Text(stringResource(R.string.label_slider_recommended, format(mark)))
            }
        }
    }
}
