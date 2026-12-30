package sh.hnet.comfychair.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.hnet.comfychair.R

/** The app's main tabs, along the top. */
enum class MainTab(@param:StringRes val label: Int, val icon: ImageVector) {
    CREATE(R.string.h3_create, Icons.Rounded.AutoAwesome),
    PREVIEWS(R.string.tab_previews, Icons.Rounded.GridView),
    EDIT(R.string.h3_edit, Icons.Rounded.Edit),
    STORY(R.string.tab_story, Icons.Rounded.AutoStories),
    WATCH(R.string.tab_watch, Icons.Rounded.Visibility),
    LIBRARY(R.string.tab_library, Icons.Rounded.Style),
    GALLERY(R.string.nav_gallery, Icons.Rounded.PhotoLibrary)
}

/**
 * Main navigation, along the top: the tabs, each with icon and label, then the cog for Settings. A tab's badge counts
 * your jobs there, or shows a dot while a result finished elsewhere waits to be seen.
 *
 * @param current The tab shown; null in Settings
 * @param onSelect A tab tapped, the one shown too
 */
@Composable
fun MainTabBar(
    current: MainTab?,
    inSettings: Boolean,
    jobs: Map<MainTab, Int>,
    unseen: Set<MainTab>,
    onSelect: (MainTab) -> Unit,
    onSettings: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(start = 4.dp)
        ) {
            Row(Modifier.weight(1f).selectableGroup()) {
                MainTab.entries.forEach { tab ->
                    TabItem(tab, tab == current, jobs[tab] ?: 0, tab in unseen, Modifier.weight(1f)) { onSelect(tab) }
                }
            }
            IconButton(onClick = onSettings) {
                Icon(
                    Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.action_settings),
                    tint = if (inSettings) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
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
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .then(if (badgeDescription != null) Modifier.semantics { stateDescription = badgeDescription } else Modifier)
            .padding(vertical = 4.dp)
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
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .padding(horizontal = 12.dp, vertical = 3.dp)
            ) { Icon(tab.icon, contentDescription = null, tint = ink) }
        }
        Text(stringResource(tab.label), style = MaterialTheme.typography.labelSmall, color = if (selected) MaterialTheme.colorScheme.onSurface else ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
