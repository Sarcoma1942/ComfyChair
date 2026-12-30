package sh.hnet.comfychair.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import sh.hnet.comfychair.storage.AppSettings

/** Light or dark: as the phone is, or always one of them. */
enum class Brightness { PHONE, LIGHT, DARK }

/** How the app looks, as chosen in Settings > Look; a change shows at once on every screen. */
object AppLook {
    private var loaded = false

    var brightness by mutableStateOf(Brightness.PHONE)
        private set

    /** The colours of the phone's wallpaper rather than the app's own */
    var wallpaper by mutableStateOf(false)
        private set

    /** The tabs along the top rather than at the bottom, by the thumb */
    var tabsOnTop by mutableStateOf(false)
        private set

    /** @param again Read once more, after a backup was restored */
    fun ensureLoaded(context: Context, again: Boolean = false) {
        if (loaded && !again) return
        loaded = true
        brightness = AppSettings.getBrightness(context)
        wallpaper = AppSettings.isWallpaperColours(context)
        tabsOnTop = AppSettings.isTabsOnTop(context)
    }

    fun setBrightness(context: Context, to: Brightness) {
        brightness = to
        AppSettings.setBrightness(context, to)
    }

    fun setWallpaper(context: Context, to: Boolean) {
        wallpaper = to
        AppSettings.setWallpaperColours(context, to)
    }

    fun setTabsOnTop(context: Context, to: Boolean) {
        tabsOnTop = to
        AppSettings.setTabsOnTop(context, to)
    }
}
