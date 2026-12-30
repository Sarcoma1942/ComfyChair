package sh.hnet.comfychair.ui.screens

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.hnet.comfychair.R
import sh.hnet.comfychair.navigation.MainRoute
import sh.hnet.comfychair.storage.FilmStorage
import sh.hnet.comfychair.ui.components.LocalMediaViewer
import sh.hnet.comfychair.ui.components.generation.FilmsSheet
import sh.hnet.comfychair.ui.components.generation.TextDialog
import sh.hnet.comfychair.ui.components.generation.TonightSheet
import sh.hnet.comfychair.ui.components.generation.rememberClipFrame
import sh.hnet.comfychair.ui.navigation.LocalScreenNavigator
import sh.hnet.comfychair.ui.navigation.LocalTabReselects
import sh.hnet.comfychair.util.AdventureMaker
import sh.hnet.comfychair.util.FilmJoiner
import sh.hnet.comfychair.util.FilmMaker
import sh.hnet.comfychair.util.StoryMaker

/** What Story should open with, asked for on the Films page. */
object StoryDoor {
    /** A new adventure is to be begun */
    var adventure = false
}

/** Everything longer than a clip: the ways to begin one, the stories under way, and the films there are. */
@Composable
fun FilmsScreen() {
    val context = LocalContext.current
    val storage = remember { FilmStorage(context) }
    val scope = rememberCoroutineScope()
    val navigate = LocalScreenNavigator.current
    val viewer = LocalMediaViewer.current
    remember {
        StoryMaker.ensureLoaded(context)
        AdventureMaker.ensureLoaded(context)
    }
    val changes by FilmStorage.changes.collectAsState()
    var version by remember { mutableStateOf(0) }
    val films by produceState(emptyList<FilmStorage.Film>(), changes, version) { value = withContext(Dispatchers.IO) { storage.films() } }
    val stories by StoryMaker.stories.collectAsState()
    val adventures by AdventureMaker.adventures.collectAsState()
    val boards by FilmMaker.boards.collectAsState()
    val joining by FilmJoiner.current.collectAsState()
    val told by produceState(emptyList<StoryMaker.Made>(), stories, adventures, boards, joining) {
        value = withContext(Dispatchers.IO) { AdventureMaker.made() + StoryMaker.made() }
    }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf(false) }
    var tonight by remember { mutableStateOf(false) }

    fun openStory(id: String) {
        if (!AdventureMaker.show(id)) {
            AdventureMaker.show("")
            StoryMaker.show(id)
        }
        navigate(MainRoute.Story)
    }

    val grid = rememberLazyGridState()
    val reselects = LocalTabReselects.current
    LaunchedEffect(reselects) { reselects.collect { if (it == MainRoute.Films) grid.animateScrollToItem(0) } }

    Column(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            state = grid,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            val whole: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan) = { GridItemSpan(maxLineSpan) }
            item(span = whole) { Text(stringResource(R.string.films_title), style = MaterialTheme.typography.headlineMedium) }
            val going = adventures.map { Triple(it.id, it.title.ifBlank { it.idea }, true) } +
                stories.filter { it.text.isNotBlank() }.map { story -> Triple(story.id, story.title.ifBlank { story.text.trim().lineSequence().first() }, false) }
            if (going.isNotEmpty()) item(span = whole) {
                Column {
                    Text(stringResource(R.string.films_going), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(going, key = { it.first }) { (id, title, adventure) ->
                            AssistChip(
                                onClick = { openStory(id) },
                                label = { Text(title.take(32), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(if (adventure) Icons.Rounded.Explore else Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            )
                        }
                    }
                }
            }
            item(span = whole) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Text(stringResource(R.string.films_yours), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    FilledTonalButton(onClick = { naming = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.films_new), modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            if (films.isEmpty() && told.isEmpty()) item(span = whole) {
                Text(stringResource(R.string.films_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(told, key = { "story_" + it.story.id }) { made ->
                val film = made.film
                Poster(
                    made.story.title.ifBlank { stringResource(R.string.tale_untitled) },
                    if (film != null) pluralStringResource(R.plurals.films_clip_count, made.of, made.of)
                    else if (made.clips == made.of) stringResource(R.string.films_story_to_join)
                    else stringResource(R.string.films_story_so_far, made.clips, made.of),
                    made.cover, plays = film != null,
                    onEdit = { openStory(made.story.id) }
                ) { if (film != null) viewer.openVideo(Uri.fromFile(film)) else openStory(made.story.id) }
            }
            items(films, key = { it.id }) { film ->
                Poster(film.name, pluralStringResource(R.plurals.films_clip_count, film.clips.size, film.clips.size), film.clips.firstOrNull()?.let { storage.clipFile(film, it) }) { open = film.id }
            }
        }
        // The ways to begin one, always by the thumb
        val scheme = MaterialTheme.colorScheme
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StartTile(Icons.Rounded.AutoStories, R.string.films_start_story, R.string.films_start_story_hint, scheme.primaryContainer, scheme.onPrimaryContainer, Modifier.weight(1f)) {
                    AdventureMaker.show("")
                    StoryMaker.add()
                    navigate(MainRoute.Story)
                }
                StartTile(Icons.Rounded.ViewCarousel, R.string.nav_storyboard, R.string.films_start_board_hint, scheme.secondaryContainer, scheme.onSecondaryContainer, Modifier.weight(1f)) { navigate(MainRoute.Storyboard) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StartTile(Icons.Rounded.Explore, R.string.films_start_adventure, R.string.films_start_adventure_hint, scheme.tertiaryContainer, scheme.onTertiaryContainer, Modifier.weight(1f)) {
                    StoryDoor.adventure = true
                    navigate(MainRoute.Story)
                }
                StartTile(Icons.Rounded.Bedtime, R.string.night_title, R.string.films_start_night_hint, scheme.surfaceContainerHighest, scheme.onSurface, Modifier.weight(1f)) { tonight = true }
            }
        }
    }

    open?.let { id ->
        FilmsSheet(
            onDismiss = {
                open = null
                version++
            },
            onScenes = { navigate(MainRoute.Storyboard) }, onStory = { navigate(MainRoute.Story) }, filmId = id
        )
    }
    if (tonight) TonightSheet { tonight = false }
    if (naming) TextDialog(stringResource(R.string.films_name_title), "", onDismiss = { naming = false }) { name ->
        naming = false
        scope.launch {
            open = withContext(Dispatchers.IO) { storage.create(name) }.id
            version++
        }
    }
}

/** A way to begin a film, and what comes of it. */
@Composable
private fun StartTile(icon: ImageVector, title: Int, about: Int, color: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.extraLarge, color = color, contentColor = ink, modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.heightIn(min = 92.dp).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(stringResource(about), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A film by its first picture. */
@Composable
private fun Poster(name: String, about: String, cover: File?, plays: Boolean = false, onEdit: (() -> Unit)? = null, onClick: () -> Unit) {
    val frame = rememberClipFrame(cover)
    Column(Modifier.clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            if (frame != null) Image(frame, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Rounded.Movie, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
            if (plays) Icon(
                Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.films_watch), tint = Color.White,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(6.dp).size(28.dp)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 10.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (onEdit != null) IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.films_open_story), modifier = Modifier.size(20.dp)) }
        }
    }
}
