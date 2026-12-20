package sh.hnet.comfychair.viewmodel

import sh.hnet.comfychair.cache.MediaStateHolder
import sh.hnet.comfychair.util.VideoUtils

/**
 * The H3 tab's Still screen: MiniMax H3 with reference images, every job a still (a short clip whose middle frame is
 * saved as a picture). The same screen as Video, with its own references, prompt and results.
 */
class StillImageViewModel : ReferenceToVideoViewModel() {
    companion object {
        const val OWNER_ID = "H3_STILL"
    }

    override val initialState = ReferenceToVideoUiState(stillMode = true)
    override val alwaysStill = true
    override val referencesDir = "h3_still_references"

    override val tag = "H3Still"
    override val ownerId = OWNER_ID
    override val prefsName = "H3StillPrefs"
    override val videoFilePrefix = VideoUtils.FilePrefix.H3_STILL
    override val previewKey = MediaStateHolder.MediaKey.H3StillPreview
    override fun videoKey(promptId: String) = MediaStateHolder.MediaKey.H3StillVideo(promptId)
    override fun currentVideoPromptId() = MediaStateHolder.getCurrentH3StillPromptId()
    override fun clearCurrentVideoPromptId() = MediaStateHolder.clearCurrentH3StillPromptId()
}
