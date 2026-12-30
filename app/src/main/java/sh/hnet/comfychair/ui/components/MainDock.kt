package sh.hnet.comfychair.ui.components

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.widthIn
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import sh.hnet.comfychair.R

/** The app's main tabs. */
enum class MainTab(@param:StringRes val label: Int, val icon: ImageVector) {
    CREATE(R.string.h3_create, Icons.Rounded.AutoAwesome),
    PREVIEWS(R.string.tab_previews, Icons.Rounded.GridView),
    TEST(R.string.tab_test, Icons.Rounded.Science),
    FILMS(R.string.films_title, Icons.Rounded.Movie),
    GALLERY(R.string.nav_gallery, Icons.Rounded.PhotoLibrary),
    LIBRARY(R.string.tab_library, Icons.Rounded.Style)
}

/** A part of the tab shown, e.g. Picture in Create. */
class DockSection(@param:StringRes val label: Int, val selected: Boolean, val busy: Boolean = false, val onClick: () -> Unit)

/** What the screen shown puts in the dock's upper row in place of sections: its own buttons, within the thumb's reach. */
class DockTools {
    var content by mutableStateOf<(@Composable RowScope.() -> Unit)?>(null)

    /** Spread over the whole row, e.g. while things are being picked */
    var alone by mutableStateOf(false)
}

val LocalDockTools = staticCompositionLocalOf { DockTools() }

/** Puts [content] in the dock for as long as the screen calling this is shown. */
@Composable
fun DockToolsOf(alone: Boolean = false, content: @Composable RowScope.() -> Unit) {
    val tools = LocalDockTools.current
    val latest by rememberUpdatedState(content)
    DisposableEffect(tools) {
        val mine: @Composable RowScope.() -> Unit = { latest() }
        tools.content = mine
        tools.alone = false
        // The next screen may have put its own there already
        onDispose { if (tools.content === mine) tools.content = null }
    }
    LaunchedEffect(tools, alone) { tools.alone = alone }
}

/** One of the screen's own buttons in the dock; [active] while it has a hand in what's shown. */
@Composable
fun DockTool(icon: ImageVector, label: String, active: Boolean = false, enabled: Boolean = true, tint: Color? = null, onClick: () -> Unit) = StackButton(
    icon, label, onClick, Modifier.height(46.dp).widthIn(min = 56.dp, max = 130.dp),
    enabled = enabled,
    tint = tint ?: if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
)

/**
 * Finding one's way around the app, at the bottom by the thumb: the tabs with the queue and the settings at their end,
 * and over them the parts of the tab shown or the screen's own buttons, where there are any. Along the top instead for those who set it so. A tab's badge
 * counts your jobs there, or shows a dot while a result finished elsewhere waits to be seen.
 *
 * @param current The tab shown; null in Settings
 * @param onSelect A tab tapped, the one shown too
 * @param queue The queue's button
 */
@Composable
fun MainDock(
    current: MainTab?,
    sections: List<DockSection>,
    tools: DockTools,
    inSettings: Boolean,
    jobs: Map<MainTab, Int>,
    unseen: Set<MainTab>,
    onSelect: (MainTab) -> Unit,
    onSettings: () -> Unit,
    onTop: Boolean,
    queue: @Composable () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(if (onTop) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding()) {
            val own = tools.content.takeIf { sections.isEmpty() }
            val filled = sections.isNotEmpty() || own != null
            // Gone when a screen has nothing for it. A moment later, as the next screen may be about to fill it
            var open by remember { mutableStateOf(filled) }
            LaunchedEffect(filled) {
                if (!filled) delay(200)
                open = filled
            }
            val upper: @Composable () -> Unit = {
                if (open || filled) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (own != null && tools.alone) Arrangement.SpaceBetween else Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .then(if (own != null && tools.alone) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                        .padding(horizontal = 8.dp)
                        .selectableGroup()
                ) {
                    if (own != null) own() else sections.forEach { Section(it) }
                }
            }
            if (!onTop) upper()
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                BoxWithConstraints(Modifier.weight(1f)) {
                    val tabs = MainTab.entries
                    val density = LocalDensity.current
                    // All beside each other while their names fit; else a row to push along, where half a tab at its end says there's more
                    val least = NARROWEST_TAB * density.fontScale.coerceIn(1f, 1.3f)
                    val width = if (maxWidth / tabs.size >= least) maxWidth / tabs.size else maxWidth / ((maxWidth / least - 0.5f).toInt().coerceAtLeast(1) + 0.5f)
                    val scroll = rememberScrollState()
                    LaunchedEffect(current, width, maxWidth) {
                        val at = tabs.indexOf(current)
                        if (at >= 0) scroll.animateScrollTo(with(density) { (width * at - (maxWidth - width) / 2).roundToPx() }.coerceAtLeast(0))
                    }
                    Row(Modifier.horizontalScroll(scroll).selectableGroup()) {
                        tabs.forEach { tab -> TabItem(tab, tab == current, jobs[tab] ?: 0, tab in unseen, Modifier.width(width)) { onSelect(tab) } }
                    }
                }
                // These two stay put while the tabs are pushed along
                queue()
                DockButton(stringResource(R.string.action_settings), onSettings) {
                    Icon(
                        Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = if (inSettings) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            if (onTop) upper()
        }
    }
}

/** A tab narrower than this has no room for its name */
private val NARROWEST_TAB = 52.dp

/** A button at the end of the tabs, narrower than an [androidx.compose.material3.IconButton] so that the tabs fit beside it. */
@Composable
fun DockButton(label: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
        .size(width = 40.dp, height = 48.dp)
        .clip(CircleShape)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .semantics { contentDescription = label }
) { content() }

@Composable
private fun Section(section: DockSection) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(if (section.selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .selectable(selected = section.selected, role = Role.Tab, onClick = section.onClick)
            .padding(horizontal = 14.dp)
    ) {
        val ink = if (section.selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        Text(stringResource(section.label), style = MaterialTheme.typography.titleMedium, color = ink, maxLines = 1)
        if (section.busy) Box(Modifier.size(7.dp).background(if (section.selected) ink else MaterialTheme.colorScheme.primary, CircleShape))
    }
}

@Composable
private fun TabItem(tab: MainTab, selected: Boolean, count: Int, dot: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val badgeDescription = when {
        count > 0 -> pluralStringResource(R.plurals.label_queue_own_jobs, count, count)
        dot -> stringResource(R.string.content_description_new_result)
        else -> null
    }
    val ink = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .then(if (badgeDescription != null) Modifier.semantics { stateDescription = badgeDescription } else Modifier)
            .padding(top = 5.dp, bottom = 6.dp)
    ) {
        BadgedBox(
            badge = {
                when {
                    count > 0 -> Badge { Text(count.toString()) }
                    dot -> Badge()
                }
            }
        ) {
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .padding(horizontal = 12.dp, vertical = 3.dp)
            ) { Icon(tab.icon, contentDescription = null, tint = ink, modifier = Modifier.size(24.dp)) }
        }
        Text(
            stringResource(tab.label),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
