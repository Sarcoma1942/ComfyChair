package sh.hnet.comfychair.ui.components.generation

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
import sh.hnet.comfychair.model.Polish
import sh.hnet.comfychair.model.Sex
import sh.hnet.comfychair.storage.PeopleStorage
import sh.hnet.comfychair.ui.components.cards.PersonColors
import sh.hnet.comfychair.ui.components.cards.PolishWords
import sh.hnet.comfychair.ui.components.cards.SexSymbol
import sh.hnet.comfychair.ui.components.cards.WardrobeEditor
import sh.hnet.comfychair.viewmodel.SourceUploads

/**
 * The People library sheet of Reference to Video: the saved people, each with their reference photos. Tapping a
 * person shows their photos to choose from (the first ones that fit [freeImageSlots] already chosen); adding puts the
 * chosen photos in the references and the person's name with their tags in the prompt ([onUse]). The pencil opens the
 * person to rename them or change their photos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeopleSheet(freeImageSlots: Int, onDismiss: () -> Unit, onUse: (personId: String, photos: List<String>) -> Unit) {
    val context = LocalContext.current
    val storage = remember { PeopleStorage(context) }
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Bumped after every change, so the lists read the storage again
    var version by remember { mutableIntStateOf(0) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var pickingId by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf(false) }

    val people by produceState(emptyList<PeopleStorage.Person>(), version) {
        value = withContext(Dispatchers.IO) { storage.people() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        val editing = editingId?.let { id -> people.firstOrNull { it.id == id } }
        val picking = pickingId?.let { id -> people.firstOrNull { it.id == id } }
        if (picking != null && editing == null) {
            PhotoPicker(
                person = picking,
                storage = storage,
                freeSlots = freeImageSlots,
                onBack = { pickingId = null },
                onAdd = { photos ->
                    scope.launch { sheetState.hide() }.invokeOnCompletion {
                        onDismiss()
                        onUse(picking.id, photos)
                    }
                }
            )
        } else if (editing != null) {
            PersonEditor(
                person = editing,
                storage = storage,
                onChanged = { version++ },
                onBack = { editingId = null },
                onDeleted = {
                    editingId = null
                    version++
                }
            )
        } else {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.people_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(onClick = { naming = true }) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.people_new), modifier = Modifier.padding(start = 6.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (people.isEmpty()) {
                    Text(
                        stringResource(R.string.people_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 480.dp)) {
                        items(people, key = { it.id }) { person ->
                            PersonRow(
                                person = person,
                                storage = storage,
                                onClick = { pickingId = person.id },
                                onEdit = { editingId = person.id }
                            )
                        }
                    }
                }
            }
        }
    }

    if (naming) {
        NameDialog(
            initial = "",
            onDismiss = { naming = false },
            onConfirm = { name ->
                naming = false
                scope.launch {
                    val person = withContext(Dispatchers.IO) { storage.create(name) }
                    version++
                    editingId = person.id
                }
            }
        )
    }
}

/** One person of the library to change, or a new one ([personId] null: their name is asked first). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonSheet(personId: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val storage = remember { PeopleStorage(context) }
    val scope = rememberCoroutineScope()
    var id by remember { mutableStateOf(personId) }
    val version by PeopleStorage.changes.collectAsState()
    val person by produceState<PeopleStorage.Person?>(null, id, version) {
        value = id?.let { withContext(Dispatchers.IO) { storage.person(it) } }
    }
    if (id == null) {
        NameDialog(
            initial = "",
            onDismiss = onDismiss,
            onConfirm = { name -> scope.launch { id = withContext(Dispatchers.IO) { storage.create(name) }.id } }
        )
        return
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        person?.let { PersonEditor(it, storage, onChanged = {}, onBack = onDismiss, onDeleted = onDismiss) }
    }
}

/** Man or woman: the colour and symbol of a person, and the words the prompt uses for them. */
@Composable
fun SexChoice(sex: Sex, onChange: (Sex) -> Unit, modifier: Modifier = Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        listOf(Sex.FEMALE to R.string.sex_female, Sex.MALE to R.string.sex_male).forEach { (choice, label) ->
            val colors = PersonColors.of(choice)
            FilterChip(
                selected = sex == choice,
                // Tapped again: not said
                onClick = { onChange(if (sex == choice) Sex.UNSET else choice) },
                label = { Text(stringResource(label)) },
                leadingIcon = { SexSymbol(choice, Modifier.size(18.dp), tint = if (sex == choice) colors.symbol else MaterialTheme.colorScheme.onSurfaceVariant) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.tone, selectedLabelColor = colors.ink)
            )
        }
    }
}

@Composable
private fun PersonRow(
    person: PeopleStorage.Person,
    storage: PeopleStorage,
    onClick: () -> Unit,
    onEdit: () -> Unit
) {
    val cover = rememberPhoto(person.photos.firstOrNull()?.let { storage.photoFile(person, it) }, 128)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            if (cover != null) {
                Image(cover, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Rounded.Person, contentDescription = null)
            }
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(person.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                SexSymbol(person.sex, Modifier.padding(start = 4.dp).size(18.dp))
            }
            Text(
                pluralStringResource(R.plurals.people_photo_count, person.photos.size, person.photos.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onEdit) {
            Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.people_edit, person.name))
        }
    }
}

@Composable
private fun PersonEditor(
    person: PeopleStorage.Person,
    storage: PeopleStorage,
    onChanged: () -> Unit,
    onBack: () -> Unit,
    onDeleted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf(false) }
    var describing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    // A photo being cropped or erased: its name and the image
    var editing by remember { mutableStateOf<Pair<String, android.graphics.Bitmap>?>(null) }
    editing?.let { (photo, bitmap) ->
        ImageEditDialog(
            image = bitmap,
            onDismiss = { editing = null },
            onDone = { edited ->
                editing = null
                scope.launch {
                    withContext(Dispatchers.IO) { storage.replacePhoto(person.id, photo, edited) }
                    onChanged()
                }
            }
        )
    }

    // Photos from the device (several at once) or the server's input folder
    val photoSource = rememberSourcePickerState()
    fun addFromDevice(uris: List<android.net.Uri>) {
        adding = true
        scope.launch {
            withContext(Dispatchers.IO) { uris.forEach { storage.addPhoto(context, person.id, it) } }
            adding = false
            onChanged()
        }
    }
    val serverFailed = stringResource(R.string.error_reference_unreadable)
    SourceSheet(
        state = photoSource,
        video = false,
        current = null,
        onDevice = { addFromDevice(listOf(it)) },
        onDeviceMultiple = { addFromDevice(it) },
        onServer = { name ->
            adding = true
            scope.launch {
                val added = withContext(Dispatchers.IO) {
                    val bitmap = try { SourceUploads.serverImage(name) } catch (_: Exception) { null }
                    bitmap != null && storage.addPhoto(person.id, bitmap)
                }
                adding = false
                if (!added) Toast.makeText(context, serverFailed, Toast.LENGTH_SHORT).show()
                onChanged()
            }
        }
    )

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.people_back))
            }
            Text(
                person.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { renaming = true }) {
                Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.people_rename))
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.people_delete))
            }
        }
        // All of it scrolls together: with a wardrobe there is more than fits
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 96.dp),
            modifier = Modifier.weight(1f, fill = false),
            contentPadding = PaddingValues(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    SexChoice(person.sex, onChange = { sex ->
                        storage.setSex(person.id, sex)
                        onChanged()
                    })
                    // The description written into the prompt with the person's tags
                    Text(
                        person.description.ifEmpty { stringResource(R.string.people_description_add) },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (person.description.isEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { describing = true }
                            .padding(vertical = 8.dp)
                    )
                    WardrobeEditor(person, storage, onChanged, Modifier.padding(vertical = 4.dp))
                    Text(
                        stringResource(R.string.people_photos_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    FilledTonalButton(
                        onClick = { photoSource.open() },
                        enabled = !adding,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            stringResource(if (adding) R.string.people_adding_photos else R.string.people_add_photos),
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }
            items(person.photos, key = { it }) { photo ->
                val bitmap = rememberPhoto(storage.photoFile(person, photo), 256)
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    if (bitmap != null) {
                        Image(bitmap, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                    IconButton(
                        onClick = {
                            scope.launch {
                                val full = withContext(Dispatchers.IO) {
                                    runCatching { BitmapFactory.decodeFile(storage.photoFile(person, photo).absolutePath) }.getOrNull()
                                }
                                if (full != null) editing = photo to full
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                    ) {
                        Icon(Icons.Rounded.Crop, contentDescription = stringResource(R.string.edit_image_title), modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { storage.removePhoto(person.id, photo) }
                                onChanged()
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.people_remove_photo), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }

    if (describing) {
        NameDialog(
            initial = person.description,
            onDismiss = { describing = false },
            onConfirm = { text ->
                describing = false
                storage.setDescription(person.id, text)
                onChanged()
            },
            title = R.string.people_description_title,
            label = R.string.people_description_label,
            allowBlank = true,
            singleLine = false,
            below = { words, change ->
                PolishWords(
                    person.id, Polish.PERSON, person.name, words, onWords = change,
                    pictures = person.photos.take(3).map { storage.photoFile(person, it) }
                )
            }
        )
    }
    if (renaming) {
        NameDialog(
            initial = person.name,
            onDismiss = { renaming = false },
            onConfirm = { name ->
                renaming = false
                scope.launch {
                    withContext(Dispatchers.IO) { storage.rename(person.id, name) }
                    onChanged()
                }
            }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.people_delete_title, person.name)) },
            text = { Text(stringResource(R.string.people_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        withContext(Dispatchers.IO) { storage.delete(person.id) }
                        onDeleted()
                    }
                }) { Text(stringResource(R.string.people_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }
}

/** A person's photos to choose from before adding them; at most [freeSlots] can be chosen. */
@Composable
private fun PhotoPicker(
    person: PeopleStorage.Person,
    storage: PeopleStorage,
    freeSlots: Int,
    onBack: () -> Unit,
    onAdd: (List<String>) -> Unit
) {
    val context = LocalContext.current
    var chosen by remember(person.id) { mutableStateOf(person.photos.take(freeSlots.coerceAtLeast(0)).toSet()) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.people_back))
            }
            Text(
                person.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            stringResource(R.string.people_pick_hint, chosen.size, freeSlots.coerceAtLeast(0)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 96.dp),
            modifier = Modifier.heightIn(max = 420.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(person.photos, key = { it }) { photo ->
                val bitmap = rememberPhoto(storage.photoFile(person, photo), 256)
                val selected = photo in chosen
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .border(
                            width = if (selected) 3.dp else 0.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            chosen = when {
                                selected -> chosen - photo
                                chosen.size < freeSlots -> chosen + photo
                                else -> {
                                    Toast.makeText(context, R.string.msg_reference_limit_images, Toast.LENGTH_SHORT).show()
                                    chosen
                                }
                            }
                        }
                ) {
                    if (bitmap != null) {
                        Image(bitmap, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                    if (selected) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .background(MaterialTheme.colorScheme.surface, CircleShape)
                        )
                    }
                }
            }
        }
        Button(
            onClick = { onAdd(person.photos.filter { it in chosen }) },
            enabled = chosen.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(pluralStringResource(R.plurals.people_add_n_photos, chosen.size, chosen.size))
        }
    }
}

@Composable
private fun NameDialog(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    title: Int = R.string.people_name_title,
    label: Int = R.string.people_name_label,
    allowBlank: Boolean = false,
    singleLine: Boolean = true,
    /** Under the field, with what's in it and the way to change that */
    below: (@Composable (String, (String) -> Unit) -> Unit)? = null
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = singleLine,
                    label = { Text(stringResource(label)) },
                    // A label of two lines rises above the field, and would be cut off by the scrolling
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                )
                below?.invoke(name) { name = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = allowBlank || name.isNotBlank()) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        }
    )
}

/** A photo file decoded small, off the main thread; null while loading or when unreadable. */
@Composable
fun rememberPhoto(file: File?, maxPx: Int): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(null, file) {
        value = if (file == null) null else withContext(Dispatchers.IO) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
                BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }
    return bitmap
}
