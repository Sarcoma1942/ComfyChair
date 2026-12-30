package sh.hnet.comfychair.ui.components.cards

import androidx.compose.ui.graphics.luminance
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Female
import androidx.compose.material.icons.rounded.Male
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.CardRow
import sh.hnet.comfychair.model.Periods
import sh.hnet.comfychair.model.Sex
import sh.hnet.comfychair.storage.CardLibrary
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.ui.components.generation.rememberPhoto

/** How a row of cards looks: its name, icon and colours (a card's fill and the words on it), the same in both themes. */
enum class RowLook(
    val row: CardRow,
    @param:StringRes val label: Int,
    @param:StringRes val hint: Int,
    @param:StringRes val editHint: Int,
    @param:StringRes val trayHint: Int,
    val icon: ImageVector,
    val color: Color,
    val tone: Color,
    val ink: Color
) {
    WHO(CardRow.WHO, R.string.board_who, R.string.board_hint_who, R.string.board_same_who, R.string.tray_hint_who,
        Icons.Rounded.Person, Color(0xFFFFB59D), Color(0xFF6B2F1C), Color(0xFFFFDBD0)),
    WEAR(CardRow.WEAR, R.string.board_wear, R.string.board_hint_wear, R.string.board_same_wear, R.string.tray_hint_wear,
        Icons.Rounded.Checkroom, Color(0xFFFFB0EC), Color(0xFFA01C8E), Color(0xFFFFE3F7)),
    WHERE(CardRow.WHERE, R.string.board_where, R.string.board_hint_where, R.string.board_same_where, R.string.tray_hint,
        Icons.Rounded.Place, Color(0xFF8FD8A8), Color(0xFF1D4D31), Color(0xFFC5F2D1)),
    WHAT(CardRow.WHAT, R.string.board_what, R.string.board_hint_what, R.string.board_same_what, R.string.tray_hint_what,
        Icons.Rounded.DirectionsRun, Color(0xFFA9C7FF), Color(0xFF224678), Color(0xFFD6E3FF)),
    HOW(CardRow.HOW, R.string.board_how, R.string.board_hint_how, R.string.board_same_how, R.string.tray_hint,
        Icons.Rounded.Videocam, Color(0xFFE3B8F5), Color(0xFF573369), Color(0xFFF6D9FF)),
    SOUNDS(CardRow.SOUNDS, R.string.board_sounds, R.string.board_hint_sounds, R.string.board_same_sounds, R.string.tray_hint,
        Icons.Rounded.MusicNote, Color(0xFFF0C65A), Color(0xFF574400), Color(0xFFFFE08D));

    companion object {
        fun of(row: CardRow): RowLook = entries.first { it.row == row }
    }
}

/** Kinds of card with a colour and a row of their own within the row they belong to, so they stand out there. */
enum class OwnLook(val section: String, val row: CardRow, @param:StringRes val shelf: Int, @param:StringRes val new: Int, val icon: ImageVector, val color: Color, val tone: Color, val ink: Color) {
    /** Whole styles, beside camera and light */
    STYLE("Style", CardRow.HOW, R.string.shelf_styles, R.string.card_new_style, Icons.Rounded.Palette, Color(0xFF6FDDE0), Color(0xFF00686D), Color(0xFFD5FBFC)),
    /** Times, beside places */
    PERIOD(Periods.SECTION, CardRow.WHERE, R.string.shelf_periods, R.string.card_new_period, Icons.Rounded.HourglassBottom, Color(0xFFBDBBFF), Color(0xFF403E99), Color(0xFFE5E3FF));

    companion object {
        fun of(section: String): OwnLook? = entries.firstOrNull { it.section == section }
        fun of(row: CardRow): OwnLook? = entries.firstOrNull { it.row == row }
    }
}

/** [color] on the page itself rather than on [tone]: too pale for a light one, where the tone stands out. */
@Composable
fun RowLook.onPage(): Color = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) tone else color

@Composable
fun OwnLook.onPage(): Color = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) tone else color

/** A person's colours: blue for a man, pink for a woman, the Who row's own when it isn't said. */
class PersonColors(val tone: Color, val ink: Color, val symbol: Color) {
    companion object {
        private val male = PersonColors(Color(0xFF1F4A73), Color(0xFFD3E8FF), Color(0xFF8CC8FF))
        private val female = PersonColors(Color(0xFF6E2A48), Color(0xFFFFDCE8), Color(0xFFFFA3C4))
        private val unset = PersonColors(RowLook.WHO.tone, RowLook.WHO.ink, RowLook.WHO.color)

        fun of(sex: Sex): PersonColors = when (sex) {
            Sex.MALE -> male
            Sex.FEMALE -> female
            Sex.UNSET -> unset
        }
    }
}

/** The names of the prompt sections, as the editor and the library show them. */
@StringRes
fun sectionLabel(section: String): Int = when (section) {
    "People" -> R.string.section_people
    "Scene" -> R.string.section_scene
    Periods.SECTION -> R.string.section_period
    "Actions" -> R.string.section_actions
    "Camera" -> R.string.section_camera
    "Lighting" -> R.string.section_lighting
    "Style" -> R.string.section_style
    "Sound" -> R.string.section_sound
    "Music" -> R.string.section_music
    else -> R.string.section_dialogue
}

/** The symbol of a man or a woman; nothing when it isn't said. */
@Composable
fun SexSymbol(sex: Sex, modifier: Modifier = Modifier, tint: Color = PersonColors.of(sex).symbol) {
    when (sex) {
        Sex.MALE -> Icon(Icons.Rounded.Male, contentDescription = stringResource(R.string.sex_male), tint = tint, modifier = modifier)
        Sex.FEMALE -> Icon(Icons.Rounded.Female, contentDescription = stringResource(R.string.sex_female), tint = tint, modifier = modifier)
        Sex.UNSET -> Unit
    }
}

/** A library person's card, to put on a board. */
fun PeopleStorage.Person.card(id: String): Card =
    Card(id, "People", name, kind = sh.hnet.comfychair.model.CardKind.PERSON, personId = this.id, sex = sex,
        outfit = wardrobe.wearing, hair = wardrobe.hairNow)

/** The cover photo of a person; null for someone only seen in a video, or without photos. */
@Composable
private fun coverFile(personId: String?, people: List<PeopleStorage.Person>): File? {
    val context = LocalContext.current
    val person = people.firstOrNull { it.id == personId } ?: return null
    val photo = person.photos.firstOrNull() ?: return null
    return remember(person.id, photo) { PeopleStorage(context).photoFile(person, photo) }
}

/** A round face with a ring in the person's colour. */
@Composable
fun Face(personId: String?, sex: Sex, people: List<PeopleStorage.Person>, size: Dp, modifier: Modifier = Modifier) {
    val colors = PersonColors.of(sex)
    val cover = rememberPhoto(coverFile(personId, people), 160)
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(colors.tone).border(2.dp, colors.symbol, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (cover != null) {
            Image(cover, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Rounded.Person, contentDescription = null, tint = colors.ink, modifier = Modifier.size(size * 0.6f))
        }
    }
}

/** The small picture a card's words were taken from, if they were. */
@Composable
fun CardPicture(card: Card, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val file = remember(card.picture) { CardLibrary.pictureFile(context, card) } ?: return
    val picture = rememberPhoto(file, 256) ?: return
    Image(picture, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = modifier.size(size))
}

/**
 * A card as a chip: a person with face, name and symbol; anything else its name in its row's colours, with the faces of
 * [doers], the people who do it.
 */
@Composable
fun CardChip(
    card: Card,
    people: List<PeopleStorage.Person>,
    modifier: Modifier = Modifier,
    doers: List<Card> = emptyList(),
    /** Whoever it's done to */
    targets: List<Card> = emptyList(),
    /** Something held over it can be dropped on it */
    highlighted: Boolean = false,
    onRemove: (() -> Unit)? = null
) {
    val look = RowLook.of(card.row)
    val colors = PersonColors.of(card.sex)
    val own = OwnLook.of(card.section)
    val tone = if (card.isPerson) colors.tone else own?.tone ?: look.tone
    val ink = if (card.isPerson) colors.ink else own?.ink ?: look.ink
    val shape = RoundedCornerShape(if (card.isPerson) 24.dp else 12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .background(tone)
            .border(if (highlighted) 3.dp else 0.dp, if (highlighted) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
            .heightIn(min = 40.dp)
    ) {
        if (card.isPerson) {
            Face(card.personId, card.sex, people, 32.dp, Modifier.padding(start = 4.dp))
        }
        if (own != null && card.picture == null) Icon(own.icon, contentDescription = null, tint = own.color, modifier = Modifier.padding(start = 10.dp).size(18.dp))
        CardPicture(card, 32.dp, Modifier.padding(start = 4.dp).clip(RoundedCornerShape(8.dp)))
        // A person with what they have on from their wardrobe
        val worn = people.firstOrNull { it.id == card.personId }?.wardrobe?.let { listOfNotNull(it.outfit(card.outfit), it.hairstyle(card.hair)) }.orEmpty()
        Column(Modifier.padding(start = if (card.isPerson) 8.dp else if (own != null) 6.dp else 12.dp, end = 4.dp).widthIn(max = 150.dp)) {
            Text(card.name, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (worn.isNotEmpty()) {
                Text(worn.joinToString(", ") { it.name }, style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (card.isPerson) SexSymbol(card.sex, Modifier.size(18.dp))
        doers.forEach { Face(it.personId, it.sex, people, 26.dp, Modifier.padding(start = 2.dp)) }
        if (targets.isNotEmpty()) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = stringResource(R.string.card_done_to, targets.joinToString(", ") { it.name }),
                tint = ink, modifier = Modifier.padding(horizontal = 2.dp).size(16.dp)
            )
            targets.forEach { Face(it.personId, it.sex, people, 26.dp, Modifier.padding(end = 2.dp)) }
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.board_remove, card.name), tint = ink, modifier = Modifier.size(16.dp))
            }
        } else {
            Box(Modifier.size(8.dp))
        }
    }
}
