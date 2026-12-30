package sh.hnet.comfychair.ui.components.generation

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import sh.hnet.comfychair.R
import sh.hnet.comfychair.cache.MediaCache
import sh.hnet.comfychair.cache.MediaCacheKey
import sh.hnet.comfychair.storage.GalleryTags
import sh.hnet.comfychair.ui.components.MediaActionsSheet
import sh.hnet.comfychair.ui.components.MetadataBottomSheet
import sh.hnet.comfychair.ui.components.SourceMedia
import sh.hnet.comfychair.ui.components.SourceTarget
import sh.hnet.comfychair.ui.components.UseAsSource
import sh.hnet.comfychair.ui.components.loadResultBitmap
import sh.hnet.comfychair.ui.components.loadResultVideo
import sh.hnet.comfychair.ui.components.mediaActionGroups
import sh.hnet.comfychair.util.AppErrors
import sh.hnet.comfychair.util.GenerationMetadata
import sh.hnet.comfychair.util.GenerationMetadataLoader
import sh.hnet.comfychair.util.GenerationOutput
import sh.hnet.comfychair.util.MediaExport

/**
 * A result the action menu acts on. Everything is loaded on demand into memory; only Save and Share write
 * anything, and only at the user's request.
 *
 * @param loadDetails Generation parameters of the result; null when they can't be read (e.g. a preview restored
 *   without its server file), which hides Details
 */
class ResultMedia(
    val isVideo: Boolean,
    val saveToGallery: suspend (Context) -> Boolean,
    val shareFile: suspend (Context) -> Uri?,
    val loadDetails: (suspend (Context) -> GenerationMetadata?)?
) {
    companion object {
        /** An image shown on the screen; [filename] etc. locate its server file for Details. */
        fun image(bitmap: Bitmap, filename: String?, subfolder: String?, type: String?) = ResultMedia(
            isVideo = false,
            saveToGallery = { context -> MediaExport.saveImage(context, bitmap) },
            shareFile = { context -> MediaExport.shareFile(context, bitmap) },
            loadDetails = filename?.takeIf { it.isNotEmpty() }?.let { name ->
                val load: suspend (Context) -> GenerationMetadata? = {
                    GenerationMetadataLoader.fromServerFile(name, subfolder.orEmpty(), type ?: "output", isVideo = false)
                }
                load
            }
        )

        /** A video shown on the screen, played from RAM or from a stored file. */
        fun video(videoUri: Uri, galleryPrefix: String) = ResultMedia(
            isVideo = true,
            saveToGallery = { context -> MediaExport.saveVideo(context, videoUri, galleryPrefix) },
            shareFile = { context -> MediaExport.shareFile(context, videoUri) },
            loadDetails = { context -> GenerationMetadataLoader.fromVideo(context, videoUri) }
        )

        /**
         * One of several results of a job, loaded from MediaCache (RAM in memory-first mode).
         *
         * @param preloaded The image the screen already shows for this result, if any
         */
        fun output(output: GenerationOutput, galleryPrefix: String, preloaded: Bitmap? = null): ResultMedia {
            if (!output.isVideo) {
                val load: suspend () -> Bitmap? = { preloaded ?: loadResultBitmap(output) }
                return ResultMedia(
                    isVideo = false,
                    saveToGallery = { context -> load()?.let { MediaExport.saveImage(context, it) } ?: false },
                    shareFile = { context -> load()?.let { MediaExport.shareFile(context, it) } },
                    loadDetails = {
                        GenerationMetadataLoader.fromServerFile(output.filename, output.subfolder, output.type, isVideo = false)
                    }
                )
            }
            val key = MediaCacheKey(output.promptId, output.filename)
            val bytes: suspend () -> ByteArray? = { MediaCache.fetchVideoBytes(key, output.subfolder, output.type) }
            return ResultMedia(
                isVideo = true,
                saveToGallery = { context -> bytes()?.let { MediaExport.saveVideo(context, it, galleryPrefix) } ?: false },
                shareFile = { context -> bytes()?.let { MediaExport.shareFile(context, it) } },
                loadDetails = { bytes()?.let { GenerationMetadataLoader.parse(it, isVideo = true) } }
            )
        }
    }
}

/**
 * Where a result can go from here ([mediaActionGroups]): each switches screens in one tap and leaves the target's prompt
 * as it is.
 *
 * @param onReference Null unless Image to Image in Editing mode has a free reference slot
 */
class ResultSendActions(val send: (SourceTarget) -> Unit, val onReference: (() -> Unit)? = null)

/** Where a picture can go. */
fun imageSendActions(onUseAsSource: UseAsSource, load: suspend () -> Bitmap?, onUseAsReference: (() -> Unit)? = null): ResultSendActions {
    val loadImage: suspend () -> SourceMedia? = { load()?.let { SourceMedia.Image(it) } }
    return ResultSendActions({ target -> onUseAsSource(target, loadImage) }, onUseAsReference)
}

/** Where a clip can go. */
fun videoSendActions(onUseAsSource: UseAsSource, loadVideo: suspend () -> SourceMedia?): ResultSendActions =
    ResultSendActions({ target -> onUseAsSource(target, loadVideo) })

/** Where a result of either kind can go. */
fun resultSendActions(onUseAsSource: UseAsSource, output: GenerationOutput, loadImage: suspend () -> Bitmap?): ResultSendActions =
    if (output.isVideo) videoSendActions(onUseAsSource) { loadResultVideo(output)?.let { SourceMedia.Video(it, GalleryTags.of(output.promptId, output.filename)) } }
    else imageSendActions(onUseAsSource, loadImage)

/**
 * The way to everything that can be done with the result shown in the preview: a named button in its corner by the thumb,
 * which opens the same sheet as in the viewer ([MediaActionsSheet]).
 *
 * @param resultNumber Position of the result among several, for the content description
 */
@Composable
fun BoxScope.ResultActionsMenu(
    media: ResultMedia,
    sendActions: ResultSendActions,
    modifier: Modifier = Modifier,
    resultNumber: Int? = null
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf(false) }

    var showDetails by remember { mutableStateOf(false) }
    var detailsLoading by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf<GenerationMetadata?>(null) }

    val description = when {
        resultNumber != null -> stringResource(R.string.content_description_result_actions_numbered, resultNumber)
        media.isVideo -> stringResource(R.string.content_description_video_actions)
        else -> stringResource(R.string.content_description_result_actions)
    }
    FilledTonalButton(
        onClick = { open = true },
        elevation = ButtonDefaults.filledTonalButtonElevation(defaultElevation = 3.dp),
        modifier = modifier
            .align(Alignment.BottomEnd)
            .padding(12.dp)
            .heightIn(min = 48.dp)
            .semantics { contentDescription = description }
    ) {
        Icon(ImageVector.vectorResource(R.drawable.ic_auto_awesome), contentDescription = null, modifier = Modifier.size(20.dp))
        Text(stringResource(R.string.actions_open), modifier = Modifier.padding(start = 8.dp))
    }

    if (open) MediaActionsSheet(
        mediaActionGroups(
            isVideo = media.isVideo,
            use = { target, _ -> sendActions.send(target) },
            onReference = sendActions.onReference,
            onSave = {
                scope.launch {
                    val messageRes = when {
                        media.saveToGallery(context) ->
                            if (media.isVideo) R.string.msg_video_saved_to_gallery else R.string.msg_image_saved_to_gallery
                        else -> if (media.isVideo) R.string.error_save_video else R.string.error_save_image
                    }
                    AppErrors.notify(context, messageRes)
                }
            },
            // The frame the preview is showing
            onSaveFrame = if (media.isVideo) ({ sendActions.send(SourceTarget.SAVE_FRAME) }) else null,
            onShare = {
                scope.launch {
                    val uri = media.shareFile(context)
                    if (uri == null) {
                        val messageRes = if (media.isVideo) R.string.error_share_video else R.string.error_share_image
                        AppErrors.notify(context, messageRes)
                    } else {
                        val kind = if (media.isVideo) MediaExport.Kind.VIDEO else MediaExport.Kind.IMAGE
                        val titleRes = if (media.isVideo) R.string.share_video else R.string.share_image
                        MediaExport.startShare(context, listOf(uri), kind.mimeType, resources.getString(titleRes))
                    }
                }
            },
            onInfo = media.loadDetails?.let { load ->
                {
                    scope.launch {
                        showDetails = true
                        detailsLoading = true
                        details = load(context)
                        detailsLoading = false
                    }
                }
            }
        ),
        onDismiss = { open = false }
    )

    if (showDetails) {
        MetadataBottomSheet(
            metadata = details,
            isLoading = detailsLoading,
            onDismiss = {
                showDetails = false
                details = null
            }
        )
    }
}
