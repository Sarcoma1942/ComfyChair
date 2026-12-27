package sh.hnet.comfychair.ui.components.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import java.text.DecimalFormatSymbols
import sh.hnet.comfychair.R
import sh.hnet.comfychair.WorkflowManager
import sh.hnet.comfychair.model.ClipLength
import sh.hnet.comfychair.workflow.WorkflowConstraintsProvider

/** How [workflowName]'s clip lengths go in seconds; null when its frame rate isn't known. [fps] is the screen's own. */
@Composable
fun rememberClipLength(workflowName: String, fps: String?): ClipLength? {
    val constraints = WorkflowConstraintsProvider.rememberConstraints("length", workflowName)
    return remember(workflowName, fps, constraints) {
        val rate = WorkflowManager.getWorkflowByName(workflowName)?.let { ClipLength.fps(it.jsonContent, fps) }
        rate?.let { ClipLength(it, constraints.min.toInt(), constraints.max.toInt(), constraints.step.toInt()) }
    }
}

/** A clip's length as a chip shows it: "10 seconds", or in frames when there is no telling how long they last. */
@Composable
fun clipLengthLabel(length: ClipLength?, frames: String): String {
    val count = frames.toIntOrNull() ?: return frames
    if (length == null) return pluralStringResource(R.plurals.label_frames_count, count, count)
    val seconds = length.seconds(count)
    seconds.toIntOrNull()?.let { return pluralStringResource(R.plurals.label_duration_seconds, it, it) }
    val point = DecimalFormatSymbols.getInstance().decimalSeparator
    return stringResource(R.string.label_seconds_value, seconds.replace('.', point))
}

/**
 * The length of a clip, set in seconds: − and + go by whole ones. [frames] and [onFramesChange] stay in frames, always
 * a number the workflow can make. Without a known frame rate ([length] null) it is the plain field in frames.
 */
@Composable
fun ClipLengthField(
    length: ClipLength?,
    workflowName: String,
    frames: String,
    onFramesChange: (String) -> Unit,
    error: String?,
    modifier: Modifier = Modifier,
    label: String? = null
) {
    if (length == null) {
        ConstrainedNumberField(NumberParameter.LENGTH, workflowName, frames, onFramesChange, error, modifier, label)
        return
    }
    // What stands in the field while typing; another length from elsewhere takes its place
    var text by remember { mutableStateOf("") }
    var made by remember { mutableStateOf<String?>(null) }
    val shown = if (made == frames) text else frames.toIntOrNull()?.let(length::seconds) ?: ""

    // A length left over from another workflow becomes the nearest one this workflow makes
    LaunchedEffect(length, frames, error) {
        val count = frames.toIntOrNull()
        if (error != null && count != null && count > 0 && length.nearest(count.toDouble()) != count) {
            onFramesChange(length.nearest(count.toDouble()).toString())
        }
    }

    NumericStepperField(
        value = shown,
        onValueChange = { typed ->
            // − and + write "10.0"
            val clean = typed.replace(',', '.').let { if (it.startsWith(shown)) it else it.removeSuffix(".0") }
            text = clean
            // Nothing usable typed (yet): no length, so nothing is generated with the one before
            made = clean.toDoubleOrNull()?.let(length::frames)?.toString().orEmpty()
            onFramesChange(made.orEmpty())
        },
        label = label ?: stringResource(R.string.label_length_seconds),
        min = 1,
        max = length.maxSeconds,
        step = 1,
        decimalPlaces = 1,
        error = if (frames.isEmpty() || error != null) stringResource(R.string.error_length_seconds, length.maxSeconds) else null,
        hint = stringResource(R.string.hint_length_seconds),
        modifier = modifier
    )
}
