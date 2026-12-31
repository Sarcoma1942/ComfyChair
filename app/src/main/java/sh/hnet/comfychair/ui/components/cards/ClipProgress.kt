package sh.hnet.comfychair.ui.components.cards

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Date
import kotlinx.coroutines.delay
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Storyboard
import sh.hnet.comfychair.util.FilmClock

/** How far the clips of [boards] are, looked at again every second while there are any to make. */
@Composable
fun rememberFilmClock(boards: List<Storyboard>): FilmClock.Reading? {
    val busy = boards.any { it.making || it.trying }
    val reading by produceState<FilmClock.Reading?>(null, boards) {
        if (!busy) value = null
        while (busy) {
            value = FilmClock.read(boards)
            delay(1000)
        }
    }
    return reading
}

/** How long it still takes and when it's ready, in words; null while that can't be told. */
@Composable
fun timeLeft(reading: FilmClock.Reading?): String? = timeLeft(reading?.left)

/** The same for so many seconds [left]. */
@Composable
fun timeLeft(left: Int?): String? {
    if (left == null) return null
    val minutes = (left + 59) / 60
    val ready = DateFormat.getTimeFormat(LocalContext.current).format(Date(System.currentTimeMillis() + left * 1000L))
    return when {
        minutes <= 1 -> stringResource(R.string.clock_nearly)
        minutes < 60 -> stringResource(R.string.clock_minutes, minutes, ready)
        else -> stringResource(R.string.clock_hours, minutes / 60, minutes % 60, ready)
    }
}

/** The clip being made: a ring that fills up, with how much is done in it; a clock on one that waits its turn. */
@Composable
fun ClipRing(now: Boolean, done: Float?, modifier: Modifier = Modifier) {
    val ring = modifier.size(34.dp)
    when {
        !now -> Icon(Icons.Rounded.Schedule, contentDescription = stringResource(R.string.clock_waiting), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.size(20.dp))
        done == null -> CircularProgressIndicator(ring, strokeWidth = 3.dp)
        else -> Box(ring, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(progress = { done }, strokeWidth = 3.dp, modifier = Modifier.fillMaxSize())
            Text(stringResource(R.string.clock_percent, (done * 100).toInt()), style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.sp), maxLines = 1)
        }
    }
}
