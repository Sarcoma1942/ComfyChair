package sh.hnet.comfychair.ui.components.generation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.util.ClipChecker
import sh.hnet.comfychair.util.FilmMaker
import sh.hnet.comfychair.util.AngleMaker
import sh.hnet.comfychair.util.PictureTester
import sh.hnet.comfychair.util.PreviewMaker
import sh.hnet.comfychair.util.StoryMaker
import sh.hnet.comfychair.util.TextWriter
import sh.hnet.comfychair.util.VideoWatcher
import sh.hnet.comfychair.util.WallMaker

/** The storyboard whose clips the job [promptId] makes. */
fun boardOf(boards: List<Storyboard>, promptId: String): Storyboard? =
    boards.firstOrNull { b -> b.scenes.any { s -> s.promptId == promptId || s.tries.any { it.promptId == promptId } } }

/** The app's own jobs that no generation screen has sent, by what they're for: films, and what's asked of Qwen. */
@Composable
fun rememberHelperJobs(): Map<String, String> {
    val boards by FilmMaker.boards.collectAsState()
    val writing by TextWriter.jobs.collectAsState()
    val watched by VideoWatcher.items.collectAsState()
    val checks by ClipChecker.checks.collectAsState()
    val stories by StoryMaker.stories.collectAsState()
    val previews by PreviewMaker.sets.collectAsState()
    val walls by WallMaker.walls.collectAsState()
    val tests by PictureTester.tests.collectAsState()
    val angles by AngleMaker.sets.collectAsState()
    val wall = stringResource(R.string.queue_wall)
    val tiny = stringResource(R.string.queue_preview)
    val film = stringResource(R.string.queue_film)
    val writes = stringResource(R.string.queue_writing)
    val watches = stringResource(R.string.queue_watching)
    return remember(boards, writing, watched, checks, stories, previews, walls, tests, angles, wall, tiny, film, writes, watches) {
        buildMap {
            PreviewMaker.jobs(previews).forEach { (id, title) -> put(id, tiny.format(title)) }
            WallMaker.jobs(walls).forEach { (id, prompt) -> put(id, wall.format(prompt.take(60))) }
            PictureTester.jobs(tests).forEach { (id, title) -> put(id, wall.format(title)) }
            AngleMaker.jobs(angles).forEach { (id, title) -> put(id, wall.format(title)) }
            checks.values.filter { it.busy }.forEach { check -> check.promptId?.let { put(it, watches) } }
            watched.forEach { item -> item.promptId?.let { put(it, watches) } }
            writing.filter { it.running }.forEach { job -> job.promptId?.let { put(it, writes) } }
            // Last: a film's job has the looks at its clips in it too
            boards.forEach { board ->
                val title = stories.firstOrNull { s -> s.chapters.any { it.boardId == board.id } }?.title.orEmpty().ifBlank { board.name }
                board.scenes.flatMap { s -> s.tries.map { it.promptId } + s.promptId }.filterNotNull().distinct().forEach { put(it, film.format(title)) }
            }
        }
    }
}
