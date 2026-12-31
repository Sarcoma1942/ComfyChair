package sh.hnet.comfychair.ui.components.cards

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import sh.hnet.comfychair.ui.components.StackButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.VideoCall
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import sh.hnet.comfychair.R
import sh.hnet.comfychair.model.Board
import sh.hnet.comfychair.model.Card
import sh.hnet.comfychair.model.CardRow
import sh.hnet.comfychair.model.EditStyle
import sh.hnet.comfychair.model.LoraFor
import sh.hnet.comfychair.model.LoraSelection
import sh.hnet.comfychair.model.Loras
import sh.hnet.comfychair.model.PromptSections
import sh.hnet.comfychair.model.Surprise
import sh.hnet.comfychair.storage.CardLibrary
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.ui.components.dialogs.ConfirmDialog
import sh.hnet.comfychair.ui.components.generation.PersonSheet
import sh.hnet.comfychair.viewmodel.ReferenceItem
import sh.hnet.comfychair.WorkflowManager.ReferenceKind
import sh.hnet.comfychair.viewmodel.ReferenceToVideoUiState
import sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.SceneWriter
import sh.hnet.comfychair.util.TextWriter

/** Edit's one picture or clip: what can be done with it. */
class EditActions(
    val onChoose: () -> Unit,
    val onOpen: (ReferenceItem) -> Unit,
    val onCrop: (ReferenceItem) -> Unit
)

/**
 * The prompt put together from cards: what goes with it at the top (Create: pictures, clips and sounds; Edit: the one
 * being changed), the rows Who, Clothing, Where, What, How and Sounds, and the tray the cards are dragged from. Something people
 * do, wear or say can be dropped on a person, and a person on it. Anything already added can be held and dragged to the
 * bin that comes up, or held and let go for a menu of what to remove.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoardPanel(
    state: ReferenceToVideoUiState,
    viewModel: ReferenceToVideoViewModel,
    still: Boolean,
    media: MediaActions,
    edit: EditActions?,
    /** Null where there are no saved sets */
    onSets: (() -> Unit)?,
    /** Makes a batch of mixes; null where Surprise me has no place */
    onSurprise: ((List<Surprise.Mix>) -> Unit)? = null,
    /** Makes tiny previews of the board, or of mixes; null where they have no place */
    onPreview: ((mixes: List<Surprise.Mix>?) -> Unit)? = null,
    onShowPreviews: () -> Unit = {},
    /** To where LoRAs are tested */
    onTest: () -> Unit = {}
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { CardLibrary.ensureLoaded(context) }
    // Cards being made of pictures turn up in the tray while it's shown
    KeepPhotosRead()
    val library by CardLibrary.cards.collectAsState()
    val drag = remember { BoardDrag() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var tab by rememberSaveable { mutableStateOf(CardRow.WHO) }
    // The tray shows the LoRAs in place of a row's cards
    var loraTab by rememberSaveable { mutableStateOf(false) }
    val loras = rememberLoras(LoraFor.H3)
    fun turnTo(row: CardRow) {
        tab = row
        loraTab = false
    }
    val board = state.board
    // Set for everything in Options, but for those the board has its own say about
    val shared = state.params.loraChain.filterNot { Loras.has(board.loras, it.name) }
    val writing = board.own?.on == true
    // What the cards come to, and what they're called
    val said = remember(state) { (board.cards.map { it.name } + viewModel.boardJob(state).prompt).joinToString("\n") }
    val away = rememberWavedAway()
    val photos = remember(state.people, state.references, board, state.editMode) { viewModel.boardPhotoFiles(state) }

    // What's open over the board
    var opened by remember { mutableStateOf<Card?>(null) }
    // Details written for these cards, also while another screen or scene was shown
    val written by TextWriter.jobs.collectAsState()
    // Written out in full before it's made, or to see it
    val writingFull = SceneWriter.works.collectAsState().value[viewModel.writesFor]
    val fullTexts by SceneWriter.written.collectAsState()
    val writesFull by SceneWriter.automatic.collectAsState()
    val writingDetails = !state.editMode && written.any { it.key == viewModel.detailsKey(state) && it.running }
    LaunchedEffect(written, state.sceneId, state.editMode) {
        if (written.any { it.key == viewModel.detailsKey(state) && it.answer != null }) viewModel.useDetails()
    }
    var creating by remember { mutableStateOf<Card?>(null) }
    // A person of the library being changed, or a new one (null inside)
    var personOpen by remember { mutableStateOf<List<String?>>(emptyList()) }
    var promptOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var previewOpen by remember { mutableStateOf(false) }
    var surpriseOpen by remember { mutableStateOf(false) }
    var loraOpen by remember { mutableStateOf<String?>(null) }
    var allLoras by remember { mutableStateOf(false) }

    fun place(card: Card, onto: String? = null) {
        // Shown where it went
        turnTo(card.row)
        viewModel.changeBoard { it.drop(card, onto) }
    }
    fun useLora(lora: LoraSelection) {
        if (board.loras.size >= LoraSelection.MAX_CHAIN_LENGTH && !Loras.has(board.loras, lora.name)) AppErrors.report(context.getString(R.string.lora_full, LoraSelection.MAX_CHAIN_LENGTH))
        else viewModel.changeBoard { it.copy(loras = Loras.put(it.loras, lora)) }
    }
    fun removeLora(name: String) = viewModel.changeBoard { it.copy(loras = Loras.remove(it.loras, name)) }
    fun drop() {
        val held = drag.held ?: return
        val card = held.card
        val lora = held.lora
        when {
            lora != null -> if (drag.overTrash) removeLora(lora.name) else if (drag.overBoard && !held.added && !Loras.has(board.loras, lora.name)) useLora(lora)
            drag.overTrash -> if (card != null) viewModel.changeBoard { it.remove(card.id) } else held.reference?.let(media.onRemove)
            card != null && drag.overBoard -> {
                val onto = drag.over
                viewModel.changeBoard { it.drop(if (held.added) card else card.forBoard(), onto) }
            }
        }
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
        Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!typingOwnPrompt(state)) Box(Modifier.fillMaxWidth()) {
                if (state.editMode && edit != null) {
                    EditSource(still, state.editItem, board.editStyle.takeUnless { writing }, edit, onRemove = viewModel::clearEditItem) { style ->
                        viewModel.changeBoard { it.copy(editStyle = style) }
                    }
                } else {
                    MediaShelf(still, state.references, photos, { board.roleOf(it.id) }, drag, media, ::drop)
                }
            }
            if (writing) {
                OwnPromptEditor(state, viewModel, Modifier.weight(1f))
                LoraHints(state.board.own?.text.orEmpty(), shared + board.loras, LoraFor.H3, away = away, onUse = { useLora(it) })
                // They count whoever wrote the prompt
                if (!typingOwnPrompt(state)) LoraRow(board.loras, shared, loras, drag = null, selected = false, onSelect = { allLoras = true }, onOpen = { loraOpen = it.name }, onRemove = ::removeLora)
                return@Column
            }
            val rows = rememberScrollState()
            // Its row is the last, and may be out of sight
            LaunchedEffect(loraTab, board.loras.size, rows.maxValue) { if (loraTab) rows.animateScrollTo(rows.maxValue) }
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .weight(1f)
                    .onGloballyPositioned { drag.board = it.boundsInWindow() }
                    .verticalScroll(rows)
            ) {
                RowLook.entries.forEach { look ->
                    BoardRow(look, board, state, drag, selected = !loraTab && tab == look.row, onSelect = { turnTo(look.row) }, onOpen = { opened = it }, onDrop = ::drop,
                        onRemove = { card -> viewModel.changeBoard { it.remove(card.id) } },
                        onTakeOff = { card, person -> viewModel.changeBoard { it.takeOff(card.id, person.id) } },
                        onChange = { card -> viewModel.changeBoard { it.replace(card) } },
                        onKeep = { card, person ->
                            // In their wardrobe and on them, in the place of the card
                            val kept = card.copy(id = CardLibrary.newId())
                            PeopleStorage(context).changeWardrobe(person.personId.orEmpty()) { it.with(kept, card.isHair) }
                            viewModel.changeBoard { it.remove(card.id).replace(if (card.isHair) person.copy(hair = kept.id) else person.copy(outfit = kept.id)) }
                        })
                }
                LoraRow(board.loras, shared, loras, drag, selected = loraTab, onSelect = { loraTab = true }, onOpen = { loraOpen = it.name }, onRemove = ::removeLora, onDrop = ::drop)
                // A scene of a film has only this one; Create has it by the thumb, below
                if (!state.editMode && onSurprise == null && board.cards.isNotEmpty() && !writingDetails) DetailsButton(
                    state, viewModel, Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp)
                )
            }
            LoraHints(said, shared + board.loras, LoraFor.H3, away = away, onUse = { useLora(it) })
            if (!state.editMode && onSurprise != null) {
                written.firstOrNull { it.key == viewModel.detailsKey(state) }?.error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
                }
                // Always in the same place, by the thumb
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    Helper(Icons.Rounded.AutoAwesome, R.string.helper_fill, Modifier.weight(1f), enabled = board.cards.isNotEmpty() && !writingDetails) { viewModel.fillInDetails() }
                    Helper(ImageVector.vectorResource(R.drawable.ic_casino), R.string.surprise_title, Modifier.weight(1f)) { surpriseOpen = true }
                    if (onPreview != null) Helper(ImageVector.vectorResource(R.drawable.ic_grid_view), R.string.tab_previews, Modifier.weight(1f)) { previewOpen = true }
                }
            }
            // The tray; the bin takes its place while something added is held
            Box(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Once a scene is under way: what would help H3 picture it, and a tap to the first of it
                        val missing = if (loraTab || state.editMode || board.cards.size < 2) emptyList() else board.missing(
                            state.references.filter { it.kind == ReferenceKind.IMAGE }.map { board.roleOf(it.id) },
                            clip = state.references.any { it.kind == ReferenceKind.VIDEO },
                            sound = still || state.references.any { it.kind == ReferenceKind.AUDIO }
                        )
                        // Where it's always seen, however little room the rows have
                        if (writingDetails) DetailsButton(state, viewModel, Modifier.weight(1f))
                        else if (writingFull != null) WritingFirst(viewModel.writesFor, writingFull, Modifier.weight(1f))
                        else Text(
                            if (missing.isEmpty()) stringResource(if (loraTab) R.string.lora_tray_hint else RowLook.of(tab).trayHint)
                            else stringResource(R.string.board_thin, missing.take(2).map { stringResource(sectionLabel(it)) }.joinToString(", ")),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (missing.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = missing.isNotEmpty(), role = Role.Button) { turnTo(CardRow.of(missing.first())) }
                                .padding(4.dp)
                        )
                        Tool(Icons.Rounded.Undo, R.string.board_undo, enabled = if (state.editMode) state.canUndoEdit else state.canUndoCreate, onClick = viewModel::undoBoard)
                        // Cards alone come back with Undo; pictures, clips, sounds and own words don't, so those are asked about
                        val beside = if (state.editMode) state.editItem != null else state.references.isNotEmpty()
                        ClearButton(enabled = beside || board != Board()) { if (beside || board.own != null) confirmClear = true else viewModel.clearAll() }
                        if (!state.editMode && onSets != null) {
                            Tool(Icons.Rounded.Bookmarks, R.string.tool_saved, onClick = onSets)
                        }
                        Tool(Icons.Rounded.Visibility, R.string.label_back_prompt) { promptOpen = true }
                    }
                    TrayTabs(tab.takeUnless { loraTab }, onLoras = { loraTab = true }) { turnTo(it) }
                    if (loraTab) LoraTray(
                        loras, board.loras, drag, ::drop, onPlace = { useLora(loraToUse(it)) }, onOpen = { loraOpen = it }, onAll = { allLoras = true }
                    )
                    else Tray(
                        tab, state, library, drag, ::drop,
                        onPlace = { place(it.forBoard()) },
                        onNew = { if (tab == CardRow.WHO) personOpen = listOf(null) else creating = newCard(tab) },
                        onNewOwn = { creating = newCard(it) }
                    )
                }
                if (drag.held?.added == true) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .matchParentSize()
                            .onGloballyPositioned { drag.trash = it.boundsInWindow() }
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (drag.overTrash) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.errorContainer)
                    ) {
                        val ink = if (drag.overTrash) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onErrorContainer
                        Icon(Icons.Rounded.Delete, contentDescription = null, tint = ink, modifier = Modifier.size(if (drag.overTrash) 48.dp else 36.dp))
                        Text(stringResource(R.string.board_trash), color = ink, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        // What's held, under the finger and a little above it so it can be seen
        drag.held?.let { held ->
            val lift = with(LocalDensity.current) { 44.dp.toPx() }
            Box(Modifier.offset { (drag.position - origin).let { IntOffset((it.x - lift).roundToInt(), (it.y - lift).roundToInt()) } }) {
                held.card?.let { CardChip(it, state.people) }
                held.lora?.let { LoraChip(it.name, strength = it.strength) }
                held.reference?.let { ReferenceThumb(it, Icons.Rounded.Image, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))) }
            }
        }
    }

    opened?.let { old ->
        val card = board.cards.firstOrNull { it.id == old.id }
        val person = card?.personId?.let { id -> state.people.firstOrNull { it.id == id } }
        fun remove() {
            opened = null
            viewModel.changeBoard { it.remove(old.id) }
        }
        when {
            card == null -> LaunchedEffect(old.id) { opened = null }
            person != null -> BoardPersonSheet(
                card, person,
                used = photos.filter { it.first.id == card.id }.map { it.second.name },
                onDismiss = { opened = null },
                onSave = { chosen, worn ->
                    opened = null
                    viewModel.changeBoard { it.replace(worn.copy(photos = chosen)) }
                },
                onEditPerson = {
                    opened = null
                    personOpen = listOf(person.id)
                },
                onRemove = ::remove
            )
            else -> CardSheet(
                card, stringResource(R.string.card_change_here),
                onDismiss = { opened = null },
                onSave = { edited ->
                    opened = null
                    viewModel.changeBoard { it.replace(edited) }
                },
                onDelete = ::remove,
                onKeep = { edited ->
                    opened = null
                    viewModel.changeBoard { it.replace(edited) }
                    CardLibrary.save(edited.copy(id = CardLibrary.newId(), by = emptyList(), to = emptyList(), seen = false, alongside = false, auto = false, inTurn = false))
                },
                doers = board.people, chosenDoers = board.doersOf(card), chosenTargets = board.targetsOf(card), people = state.people
            )
        }
    }
    loraOpen?.let { name ->
        val own = board.loras.firstOrNull { Loras.key(it.name) == Loras.key(name) }
        val everywhere = shared.firstOrNull { Loras.key(it.name) == Loras.key(name) }
        LoraSheet(
            name, onDismiss = { loraOpen = null }, strength = (own ?: everywhere)?.strength, shared = own == null && everywhere != null, missing = loras.lacks(name),
            onStrength = { useLora(LoraSelection(name, it)) },
            onAdd = if (own != null || everywhere != null) null else ({ useLora(loraToUse(name)) }),
            onRemove = if (own == null) null else ({ removeLora(name) })
        )
    }
    if (allLoras) {
        // One change, however many are picked
        var chosen by remember { mutableStateOf(board.loras) }
        LoraPicker(chosen, LoraFor.H3, onDismiss = {
            allLoras = false
            val picked = chosen
            viewModel.changeBoard { it.copy(loras = picked) }
        }) { chosen = it }
    }
    creating?.let { card ->
        CardSheet(
            card, stringResource(R.string.card_new),
            onDismiss = { creating = null },
            onSave = { made ->
                creating = null
                CardLibrary.save(made.copy(by = emptyList(), to = emptyList()))
                if (made.by.isNotEmpty() || made.to.isNotEmpty()) place(made.forBoard())
            },
            doers = board.people, people = state.people, peopleHint = stringResource(R.string.card_people_hint)
        )
    }
    if (personOpen.isNotEmpty()) PersonSheet(personOpen.first(), onDismiss = { personOpen = emptyList() })
    if (promptOpen) {
        val full = remember(state, fullTexts, writesFull) { viewModel.toWrite(state)?.let { fullTexts[it.key] } }
        val prompt = viewModel.withLoraWords(state, full ?: remember(state) { viewModel.boardJob(state).prompt })
        PromptSheet(
            prompt,
            isFull = full != null,
            words = if (state.editMode || still) null else remember(prompt) { PromptSections.detailWords(prompt) },
            onDismiss = { promptOpen = false },
            details = if (state.editMode || prompt.isBlank()) null else ({
                if (!still && board.own?.on != true) WriteFirst(state, viewModel, onStart = { promptOpen = false })
                if (still || board.own?.on == true || !writesFull) DetailsButton(state, viewModel, onStart = { promptOpen = false })
            }),
            onEdit = {
                promptOpen = false
                viewModel.writeOwn(prompt)
            },
            onGoOn = if (board.own?.text.isNullOrBlank()) null else ({
                promptOpen = false
                viewModel.useOwn(true)
            }),
            onWriteMyself = {
                promptOpen = false
                viewModel.onBoardModeChange(false)
            }
        )
    }
    if (surpriseOpen && onSurprise != null) {
        SurpriseSheet(
            board, state.people, still,
            onDismiss = { surpriseOpen = false },
            onTry = { mix ->
                surpriseOpen = false
                viewModel.changeBoard { mix.board }
            },
            onMake = { mixes ->
                surpriseOpen = false
                onSurprise(mixes)
            },
            onPreview = onPreview?.let { make ->
                { mixes ->
                    surpriseOpen = false
                    make(mixes)
                }
            }
        )
    }
    if (previewOpen && onPreview != null) PreviewStartSheet(
        ready = board.cards.isNotEmpty() || state.references.isNotEmpty(),
        onDismiss = { previewOpen = false },
        onMake = {
            previewOpen = false
            onPreview(null)
        },
        onTest = {
            previewOpen = false
            onTest()
        },
        onShow = {
            previewOpen = false
            onShowPreviews()
        }
    )
    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.title_h3_clear_all),
            text = stringResource(R.string.board_clear_text),
            confirmLabel = stringResource(R.string.button_h3_clear_all),
            onConfirm = {
                confirmClear = false
                viewModel.clearAll()
            },
            onDismiss = { confirmClear = false },
            destructive = true
        )
    }
}

/** Between two actions: whether the second comes after the first or happens along with it. A tap changes it. */
@Composable
private fun MomentSwitch(alongside: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val ink = if (alongside) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(shape)
            .background(if (alongside) MaterialTheme.colorScheme.primary else Color.Transparent)
            .border(1.dp, if (alongside) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, shape)
            .toggleable(alongside, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(stringResource(if (alongside) R.string.board_same_time else R.string.board_then), style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
        // It can be tapped
        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun Tool(icon: ImageVector, label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    StackButton(icon, stringResource(label), onClick, Modifier.heightIn(min = 42.dp).widthIn(min = 48.dp), enabled = enabled)
}

/** Takes everything off the board: in red, as it's often looked for. */
@Composable
private fun ClearButton(enabled: Boolean, onClick: () -> Unit) {
    StackButton(
        Icons.Rounded.DeleteSweep, stringResource(R.string.button_clear), onClick, Modifier.heightIn(min = 42.dp).widthIn(min = 48.dp),
        enabled = enabled, tint = MaterialTheme.colorScheme.error
    )
}

/** Something that helps to come up with a scene. */
@Composable
private fun Helper(icon: ImageVector, label: Int, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 6.dp), shape = RoundedCornerShape(14.dp),
        modifier = modifier.height(42.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        FitText(stringResource(label), MaterialTheme.typography.labelLarge, LocalContentColor.current, Modifier.padding(start = 6.dp))
    }
}

/** On one line, a little smaller where the phone's letters are large and it wouldn't fit. */
@Composable
internal fun FitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) = BasicText(
    text, modifier, style = style.copy(color = color), maxLines = 1,
    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp)
)

/** One row of the board: its name, and its cards or what to put there. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoardRow(
    look: RowLook,
    board: Board,
    state: ReferenceToVideoUiState,
    drag: BoardDrag,
    selected: Boolean,
    onSelect: () -> Unit,
    onOpen: (Card) -> Unit,
    onDrop: () -> Unit,
    onRemove: (Card) -> Unit,
    onTakeOff: (card: Card, person: Card) -> Unit,
    onChange: (Card) -> Unit,
    /** Something worn is put in the wardrobe of who wears it */
    onKeep: (card: Card, person: Card) -> Unit
) {
    val cards = board.row(look.row)
    val held = drag.held?.card
    val lit = drag.overBoard && drag.over == null && held?.row == look.row
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (lit) look.tone else MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(if (selected) 1.dp else 0.dp, if (selected) look.onPage() else Color.Transparent, shape)
            .clickable(onClick = onSelect)
            .heightIn(min = 42.dp)
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(56.dp).clip(RoundedCornerShape(8.dp)).background(look.tone).padding(vertical = 1.dp)
        ) {
            Icon(look.icon, contentDescription = null, tint = look.color, modifier = Modifier.size(18.dp))
            FitText(stringResource(look.label), MaterialTheme.typography.labelSmall, look.ink)
        }
        if (cards.isEmpty()) {
            Text(
                stringResource(if (state.editMode && board.editStyle != EditStyle.SMOOTH) look.editHint else look.hint),
                style = MaterialTheme.typography.bodyMedium,
                color = if (lit) look.ink else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f).padding(start = 6.dp)
            ) {
                cards.forEachIndexed { i, card ->
                    key(card.id) {
                        if (look.row == CardRow.WHAT && i > 0) MomentSwitch(card.alongside, Modifier.align(Alignment.CenterVertically)) { onChange(card.copy(alongside = it, auto = false)) }
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            CardChip(
                                card, state.people,
                                doers = if (board.people.size > 1 || card.by.isNotEmpty()) board.doersOf(card) else emptyList(),
                                targets = board.targetsOf(card),
                                highlighted = drag.over == card.id,
                                onRemove = { onRemove(card) },
                                modifier = Modifier
                                    .alpha(if (drag.held?.id == card.id) 0.3f else 1f)
                                    .dropTarget(drag, card.id)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpen(card) }
                                    .dragSource(drag, Held(card, added = true), onHold = { menu = true }, onDrop = onDrop)
                            )
                            CardMenu(
                                menu, card, board,
                                onDismiss = { menu = false },
                                onOpen = { onOpen(card) },
                                onRemove = { onRemove(card) },
                                onTakeOff = onTakeOff,
                                onChange = onChange,
                                onKeep = board.doersOf(card).singleOrNull()?.takeIf { card.section == "People" && !card.isPerson && it.personId != null }?.let { person -> { onKeep(card, person) } },
                                keepName = board.doersOf(card).firstOrNull()?.name.orEmpty()
                            )
                        }
                    }
                }
            }
        }
    }
}

/** What holding a card offers: to change it, to take what was dropped on it off again, and to remove it. */
@Composable
private fun CardMenu(
    open: Boolean,
    card: Card,
    board: Board,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    onTakeOff: (card: Card, person: Card) -> Unit,
    onChange: (Card) -> Unit,
    /** Null where it's nobody's to keep */
    onKeep: (() -> Unit)?,
    keepName: String
) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        @Composable
        fun choice(text: String, onClick: () -> Unit) = DropdownMenuItem(text = { Text(text) }, onClick = {
            onDismiss()
            onClick()
        })
        choice(stringResource(R.string.card_change), onOpen)
        if (card.isPerson) {
            // What they do, wear and say
            board.of(card).forEach { thing -> choice(stringResource(R.string.board_remove, thing.name)) { onTakeOff(thing, card) } }
        } else {
            if (onKeep != null) choice(stringResource(R.string.wardrobe_keep, keepName), onKeep)
            if (card.section == "Actions" && !card.pair && board.doersOf(card).size > 1) {
                choice(stringResource(if (card.inTurn) R.string.board_all_at_once else R.string.board_in_turn)) { onChange(card.copy(inTurn = !card.inTurn)) }
            }
            board.doersOf(card).takeIf { it.size > 1 }?.forEach { person ->
                choice(stringResource(R.string.board_take_off, person.name)) { onTakeOff(card, person) }
            }
        }
        choice(stringResource(R.string.board_remove, card.name), onRemove)
    }
}

/** The tray's tabs, one for each row, in its colours, and with [onLoras] one for the LoRAs; [tab] is null while that's the one. */
@Composable
fun TrayTabs(tab: CardRow?, onLoras: (() -> Unit)? = null, onChange: (CardRow) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        @Composable
        fun one(name: String, icon: ImageVector, selected: Boolean, color: Color, tone: Color, ink: Color, page: Color, onClick: () -> Unit) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    // Longer names get more room, so all of them can be read on a narrow phone
                    .weight(name.length + 4f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) tone else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .selectable(selected, role = Role.Tab, onClick = onClick)
                    .padding(vertical = 4.dp)
            ) {
                Icon(icon, contentDescription = null, tint = if (selected) color else page, modifier = Modifier.size(20.dp))
                FitText(name, MaterialTheme.typography.labelMedium, if (selected) ink else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        RowLook.entries.forEach { look ->
            one(stringResource(look.label), look.icon, look.row == tab, look.color, look.tone, look.ink, look.onPage()) { onChange(look.row) }
        }
        if (onLoras != null) one(stringResource(R.string.label_lora), LoraLook.icon, tab == null, LoraLook.color, LoraLook.tone, LoraLook.ink, LoraLook.onPage(), onLoras)
    }
}

/**
 * The cards of the row [tab] to drag up or tap: for Who the library's faces. For How the styles are under camera and
 * light, each scrolling by itself. Long rows can be looked through at once.
 */
@Composable
private fun Tray(
    tab: CardRow,
    state: ReferenceToVideoUiState,
    library: List<Card>,
    drag: BoardDrag,
    onDrop: () -> Unit,
    onPlace: (Card) -> Unit,
    onNew: () -> Unit,
    onNewOwn: (OwnLook) -> Unit
) {
    val own = OwnLook.of(tab)
    val cards = library.filter { it.row == tab && it.section != own?.section }
    val apart = library.filter { it.row == tab && it.section == own?.section }
    val faces = if (tab == CardRow.WHO) state.people.map { it.card(it.id) } else emptyList()
    // The list being looked through as a whole
    var all by remember(tab) { mutableStateOf<TrayList?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val chip: @Composable (Card) -> Unit = { card ->
            CardChip(
                card, state.people,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onPlace(card) }
                    .dragSource(drag, Held(card), upwards = true, onDrop = onDrop)
            )
        }
        if (tab == CardRow.WHO) TrayRow(tab, faces, 64.dp, onAll = { all = TrayList.FACES }, last = { NewButton(R.string.people_new, onNew) }) { card ->
            TrayFace(card, state, Modifier.clickable { onPlace(card) }.dragSource(drag, Held(card), upwards = true, onDrop = onDrop))
        }
        else TrayRow(
            tab, cards, if (own != null) 40.dp else 64.dp, onAll = { all = TrayList.CARDS },
            last = { NewButton(if (tab == CardRow.WEAR) R.string.card_new_clothes else R.string.card_new, onNew) }, one = chip
        )
        if (own != null) {
            TrayRow(tab, apart, 40.dp, onAll = { all = TrayList.OWN }, last = { NewButton(own.new) { onNewOwn(own) } }, one = chip)
        }
    }
    all?.let { list ->
        TraySheet(when (list) { TrayList.FACES -> faces; TrayList.CARDS -> cards; TrayList.OWN -> apart }, state, onDismiss = { all = null }) { card ->
            all = null
            onPlace(card)
        }
    }
}

private enum class TrayList { FACES, CARDS, OWN }

/** More than fit beside each other, so there's a way to see them all */
private const val MANY = 6

/** One row of the tray, with a button to see [cards] all at once in front when there are many. */
@Composable
private fun TrayRow(tab: CardRow, cards: List<Card>, height: Dp, onAll: () -> Unit, last: @Composable () -> Unit, one: @Composable (Card) -> Unit) {
    val scroll = key(tab) { rememberLazyListState() }
    // One that's just been made may belong anywhere in the row: it's brought into sight
    var known by remember(tab) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(tab, cards) {
        val made = cards.indices.filter { cards[it].id !in known }
        val first = known.isEmpty()
        known = cards.mapTo(HashSet()) { it.id }
        if (!first && made.size == 1) scroll.animateScrollToItem(made[0])
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(height)) {
        if (cards.size > MANY) {
            if (height >= 56.dp) Tool(Icons.Rounded.Search, R.string.tray_all, onClick = onAll)
            // Two rows leave no room for the words under it
            else Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onAll).padding(start = 6.dp, end = 10.dp)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.tray_all), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                Text(stringResource(R.string.gallery_filter_all), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LazyRow(
            state = scroll,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            items(cards, key = { it.id }) { one(it) }
            // Without a key: the row would hold on to it, and open at its end, when the cards arrive after it
            item { last() }
        }
    }
}

@Composable
private fun TrayFace(card: Card, state: ReferenceToVideoUiState, modifier: Modifier = Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp).clip(RoundedCornerShape(12.dp)).then(modifier)) {
        Box {
            Face(card.personId, card.sex, state.people, 48.dp)
            SexSymbol(card.sex, Modifier.align(Alignment.BottomEnd).size(18.dp).clip(RoundedCornerShape(9.dp)).background(PersonColors.of(card.sex).tone))
        }
        Text(card.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** All of a long row at once, by name if need be; a tap puts one on the board. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TraySheet(cards: List<Card>, state: ReferenceToVideoUiState, onDismiss: () -> Unit, onPlace: (Card) -> Unit) {
    var name by remember { mutableStateOf("") }
    val found = cards.filter { name.isBlank() || it.name.contains(name.trim(), ignoreCase = true) }
    CardSheetFrame(stringResource(R.string.tray_all), onDismiss) {
        OutlinedTextField(
            name, { name = it },
            label = { Text(stringResource(R.string.tray_name)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(min = 240.dp)) {
            found.forEach { card ->
                key(card.id) {
                    if (card.isPerson) TrayFace(card, state, Modifier.clickable { onPlace(card) })
                    else CardChip(card, state.people, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { onPlace(card) })
                }
            }
        }
    }
}

@Composable
private fun NewButton(label: Int, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 10.dp)
    ) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp))
    }
}

/** Edit's picture or clip, and for a clip what to do with it: change it, smooth it into one video, or carry it on. */
@Composable
private fun EditSource(
    still: Boolean,
    item: ReferenceItem?,
    /** Null while the prompt is the user's own: it says what's done */
    style: EditStyle?,
    actions: EditActions,
    onRemove: () -> Unit,
    onStyle: (EditStyle) -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val icon = if (still) Icons.Rounded.AddPhotoAlternate else Icons.Rounded.VideoCall
    if (item == null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().height(68.dp).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer).clickable(onClick = actions.onChoose)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(
                stringResource(if (still) R.string.h3_edit_choose_image else R.string.edit_choose_video_or_gif),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReferenceThumb(item, icon, Modifier.size(68.dp).clip(shape).clickable { actions.onOpen(item) })
        Column(Modifier.weight(1f)) {
            if (!still && style != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf(
                        EditStyle.CHANGE to R.string.edit_style_change,
                        EditStyle.SMOOTH to R.string.edit_style_smooth,
                        EditStyle.CARRY_ON to R.string.edit_style_carry_on
                    ).forEach { (choice, label) ->
                        FilterChip(selected = style == choice, onClick = { onStyle(choice) }, label = { Text(stringResource(label)) }, modifier = Modifier.height(36.dp))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (still) Tool(Icons.Rounded.Crop, R.string.h3_edit_crop_erase) { actions.onCrop(item) }
                Tool(Icons.Rounded.SwapHoriz, R.string.h3_edit_change, onClick = actions.onChoose)
                Tool(Icons.Rounded.Delete, R.string.card_remove, onClick = onRemove)
            }
        }
    }
}
