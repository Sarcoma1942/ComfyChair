package sh.hnet.comfychair.util

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** "Reuse" on an output's details: its recipe sent to the screen that made it (handled by the navigation host). */
object RecipeReuse {
    private val _requests = MutableSharedFlow<GenerationMetadata>(extraBufferCapacity = 1)
    val requests: SharedFlow<GenerationMetadata> = _requests

    fun request(metadata: GenerationMetadata) {
        _requests.tryEmit(metadata)
    }
}
