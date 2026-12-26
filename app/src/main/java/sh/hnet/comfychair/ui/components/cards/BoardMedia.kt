package sh.hnet.comfychair.ui.components.cards

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import sh.hnet.comfychair.R
import sh.hnet.comfychair.WorkflowManager.ReferenceKind
import sh.hnet.comfychair.ui.components.generation.SourceSheet
import sh.hnet.comfychair.ui.components.generation.rememberSourcePickerState
import sh.hnet.comfychair.ui.components.generation.ImageEditDialog
import sh.hnet.comfychair.ui.screens.ReferencePreviewDialog
import sh.hnet.comfychair.viewmodel.ReferenceItem
import sh.hnet.comfychair.viewmodel.ReferenceToVideoViewModel

/** The tools for the pictures, clips and sounds of [viewModel]'s Create, with the pickers and dialogs they open. */
@Composable
fun rememberMediaActions(viewModel: ReferenceToVideoViewModel): MediaActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Images and videos: from the device or the server's input folder; audio from the device only
    val imagePicker = rememberSourcePickerState()
    SourceSheet(
        state = imagePicker,
        video = false,
        current = null,
        onDevice = { uri -> viewModel.addReference(context, uri, ReferenceKind.IMAGE) },
        onServer = { name -> viewModel.addServerReference(context, name, ReferenceKind.IMAGE) }
    )
    val videoPicker = rememberSourcePickerState()
    SourceSheet(
        state = videoPicker,
        video = true,
        current = null,
        allowGif = true,
        onDevice = { uri -> viewModel.addReference(context, uri, ReferenceKind.VIDEO) },
        onServer = { name -> viewModel.addServerReference(context, name, ReferenceKind.VIDEO) }
    )
    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.addReference(context, uri, ReferenceKind.AUDIO)
    }

    // Swap: a reference changed for another file in the same place, so its tag stays the same
    var swapping by remember { mutableStateOf<ReferenceItem?>(null) }
    val swapPicker = rememberSourcePickerState()
    SourceSheet(
        state = swapPicker,
        video = swapping?.kind == ReferenceKind.VIDEO,
        current = null,
        allowGif = true,
        onDevice = { uri -> swapping?.let { viewModel.swapReferenceFromDevice(context, it.id, uri) } },
        onServer = { name -> swapping?.let { viewModel.swapReferenceFromServer(context, it.id, name) } }
    )
    val swapAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val item = swapping
        if (uri != null && item != null) viewModel.swapReferenceFromDevice(context, item.id, uri)
    }

    // An image being cropped or erased: its id and the full-size image
    var editing by remember { mutableStateOf<Pair<String, android.graphics.Bitmap>?>(null) }
    editing?.let { (id, bitmap) ->
        ImageEditDialog(
            image = bitmap,
            onDismiss = { editing = null },
            onDone = { edited ->
                editing = null
                viewModel.replaceReferenceImage(context, id, edited)
            }
        )
    }
    var preview by remember { mutableStateOf<ReferenceItem?>(null) }
    preview?.let { item ->
        ReferencePreviewDialog(item = item, tags = "", onInsertTag = null, onDismiss = { preview = null })
    }

    return remember(viewModel) {
        MediaActions(
            onAdd = { kind ->
                when (kind) {
                    ReferenceKind.IMAGE -> imagePicker.open()
                    ReferenceKind.VIDEO -> videoPicker.open()
                    ReferenceKind.AUDIO -> pickAudio.launch("audio/*")
                }
            },
            onOpen = { preview = it },
            onCrop = { item ->
                scope.launch {
                    val bitmap = viewModel.loadForEditing(item)
                    if (bitmap == null) Toast.makeText(context, R.string.error_reference_unreadable, Toast.LENGTH_SHORT).show()
                    else editing = item.id to bitmap
                }
            },
            onSwap = { item ->
                swapping = item
                if (item.kind == ReferenceKind.AUDIO) swapAudio.launch("audio/*") else swapPicker.open()
            },
            onSound = { item, on -> viewModel.onReferenceSoundChange(item.id, on) },
            onRole = { item, role -> viewModel.changeBoard { it.copy(pictureRoles = it.pictureRoles + (item.id to role)) } },
            onRemove = { viewModel.removeReference(it.id) }
        )
    }
}
