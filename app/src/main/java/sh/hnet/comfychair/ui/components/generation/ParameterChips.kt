package sh.hnet.comfychair.ui.components.generation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R
import sh.hnet.comfychair.ui.components.config.CommonGenerationState
import sh.hnet.comfychair.ui.components.shared.ClipLengthField
import sh.hnet.comfychair.ui.components.shared.ConstrainedNumberField
import sh.hnet.comfychair.ui.components.shared.NumberParameter
import sh.hnet.comfychair.ui.components.shared.clipLengthLabel
import sh.hnet.comfychair.ui.components.shared.rememberClipLength
import sh.hnet.comfychair.ui.components.shared.TooltipIconButton
import sh.hnet.comfychair.viewmodel.base.BaseGenerationViewModel

private val PopupWidth = 280.dp

/**
 * The dock's parameter chips, after the workflow chip: one fixed set in a fixed order (seed, steps, size or
 * megapixels, length, scale), each only when the workflow has that field – the options sheet's quick fields. A chip shows the value; tapping it opens
 * a small popup above it with the same control as the options sheet. Values apply at once; tapping outside closes it.
 */
@Composable
fun ParameterChips(state: CommonGenerationState, viewModel: BaseGenerationViewModel<*>) {
    val caps = state.capabilities
    val workflowName = state.selectedWorkflow

    if (caps.hasSeed) SeedChip(state, viewModel)
    RunsChip()
    if (caps.hasSteps) {
        val steps = state.steps.toIntOrNull()
        ParameterChip(
            title = stringResource(R.string.label_steps),
            label = steps?.let { pluralStringResource(R.plurals.label_steps_count, it, it) } ?: state.steps,
            isError = state.stepsError != null
        ) {
            ConstrainedNumberField(NumberParameter.STEPS, workflowName, state.steps, viewModel::onStepsChange, state.stepsError)
        }
    }
    if (caps.hasWidth && caps.hasHeight && caps.hasMegapixels) {
        // Width and height as the shape only (set in the options sheet), megapixels as the size (MiniMax H3 Refs): the
        // size chip shows the resolution the workflow works out from them, rounded to multiples of 32 as it does
        val a = state.width.toDoubleOrNull()
        val b = state.height.toDoubleOrNull()
        val mp = state.megapixels.toDoubleOrNull()
        val resolution = if (a != null && b != null && mp != null && a > 0 && b > 0 && mp > 0) {
            fun side(x: Double, y: Double) = maxOf(32L, Math.round(Math.sqrt(mp * 1048576 * x / y) / 32) * 32)
            "${side(a, b)}×${side(b, a)}"
        } else {
            stringResource(R.string.label_megapixels_value, state.megapixels)
        }
        ParameterChip(
            title = stringResource(R.string.label_size),
            label = resolution,
            isError = state.megapixelsError != null
        ) {
            ConstrainedNumberField(
                NumberParameter.MEGAPIXELS, workflowName, state.megapixels, viewModel::onMegapixelsChange, state.megapixelsError
            )
        }
    } else if (caps.hasWidth && caps.hasHeight) {
        ParameterChip(
            title = stringResource(R.string.label_size),
            label = "${state.width}×${state.height}",
            isError = state.widthError != null || state.heightError != null
        ) {
            // One under the other: side by side, a menu-wide popup leaves too little room for four digits
            ConstrainedNumberField(NumberParameter.WIDTH, workflowName, state.width, viewModel::onWidthChange, state.widthError)
            ConstrainedNumberField(NumberParameter.HEIGHT, workflowName, state.height, viewModel::onHeightChange, state.heightError)
        }
    } else if (caps.hasMegapixels) {
        ParameterChip(
            title = stringResource(R.string.label_megapixels),
            label = stringResource(R.string.label_megapixels_value, state.megapixels),
            isError = state.megapixelsError != null
        ) {
            ConstrainedNumberField(
                NumberParameter.MEGAPIXELS, workflowName, state.megapixels, viewModel::onMegapixelsChange, state.megapixelsError
            )
        }
    }
    if (caps.hasLength) {
        val length = rememberClipLength(workflowName, state.fps.takeIf { caps.hasFrameRate })
        ParameterChip(
            title = stringResource(R.string.label_length),
            label = clipLengthLabel(length, state.length),
            isError = state.lengthError != null
        ) {
            ClipLengthField(length, workflowName, state.length, viewModel::onLengthChange, state.lengthError)
        }
    }
    if (caps.hasScaleBy) {
        ParameterChip(
            title = stringResource(R.string.label_scale_by),
            label = stringResource(R.string.label_scale_value, state.scaleBy),
            isError = state.scaleByError != null
        ) {
            ConstrainedNumberField(NumberParameter.SCALE_BY, workflowName, state.scaleBy, viewModel::onScaleByChange, state.scaleByError)
        }
    }
}

/** How many jobs one tap on Generate queues: variations, each with a new seed while Seed is random. */
object JobRuns {
    var count by mutableStateOf(1)
    const val MAX = 10
}

@Composable
private fun RunsChip() {
    ParameterChip(
        title = stringResource(R.string.label_runs),
        label = stringResource(R.string.label_runs_value, JobRuns.count),
        icon = ImageVector.vectorResource(R.drawable.ic_casino)
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { if (JobRuns.count > 1) JobRuns.count-- }, enabled = JobRuns.count > 1) { Text("−", style = MaterialTheme.typography.titleLarge) }
            Text(
                JobRuns.count.toString(),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { if (JobRuns.count < JobRuns.MAX) JobRuns.count++ }, enabled = JobRuns.count < JobRuns.MAX) { Text("+", style = MaterialTheme.typography.titleLarge) }
        }
        Text(stringResource(R.string.label_runs_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Seed: a die when random, a lock and the number when fixed; the popup switches between them. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SeedChip(state: CommonGenerationState, viewModel: BaseGenerationViewModel<*>) {
    val lastSeed by viewModel.lastSeed.collectAsState()
    ParameterChip(
        title = stringResource(R.string.label_seed),
        label = if (state.randomSeed) stringResource(R.string.option_seed_random) else state.seed,
        icon = if (state.randomSeed) ImageVector.vectorResource(R.drawable.ic_casino) else ImageVector.vectorResource(R.drawable.ic_lock),
        isError = !state.randomSeed && state.seedError != null
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            ToggleButton(
                checked = state.randomSeed,
                onCheckedChange = { if (it && !state.randomSeed) viewModel.onRandomSeedToggle() },
                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                modifier = Modifier.weight(1f)
            ) { Text(stringResource(R.string.option_seed_random)) }
            ToggleButton(
                checked = !state.randomSeed,
                onCheckedChange = { if (it && state.randomSeed) viewModel.onRandomSeedToggle() },
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                modifier = Modifier.weight(1f)
            ) { Text(stringResource(R.string.option_seed_fixed)) }
        }
        // A plain field across the popup: a seed has up to 19 digits, and stepping it by one means nothing
        OutlinedTextField(
            value = state.seed,
            onValueChange = viewModel::onSeedChange,
            label = { Text(stringResource(R.string.label_seed)) },
            enabled = !state.randomSeed,
            singleLine = true,
            isError = state.seedError != null,
            supportingText = state.seedError?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            trailingIcon = {
                TooltipIconButton(
                    ImageVector.vectorResource(R.drawable.ic_casino),
                    stringResource(R.string.label_randomize_seed),
                    viewModel::onRandomizeSeed,
                    enabled = !state.randomSeed
                )
            },
            modifier = Modifier.fillMaxWidth()
        )
        // The seed the last job of this screen actually got, also when it was random
        TextButton(onClick = viewModel::onReuseLastSeed, enabled = lastSeed != null) {
            Icon(ImageVector.vectorResource(R.drawable.ic_history), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.button_reuse_last_seed),
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

/**
 * A chip with a value that opens a small popup above it; the chip looks selected while the popup is open.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ParameterChip(
    title: String,
    label: String,
    isError: Boolean = false,
    icon: ImageVector? = null,
    content: @Composable () -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = open,
            onClick = { open = true },
            label = {
                Text(
                    label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 160.dp),
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            leadingIcon = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) } },
            modifier = Modifier.semantics { contentDescription = "$title, $label" }
        )
        DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                Column(
                    modifier = Modifier
                        .width(PopupWidth)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth())
                    content()
                }
            }
        }
    }
}
