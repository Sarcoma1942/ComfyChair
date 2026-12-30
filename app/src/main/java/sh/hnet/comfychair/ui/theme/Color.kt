package sh.hnet.comfychair.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/*
 * The app's own colours: ink and lamplight, as in a cinema. Quiet blue-black (or warm paper) behind, so the pictures and
 * the cards' own colours stand out, and amber for what's to be tapped.
 */

internal val InkColors = darkColorScheme(
    primary = Color(0xFFFFC266),
    onPrimary = Color(0xFF412900),
    primaryContainer = Color(0xFF5E4110),
    onPrimaryContainer = Color(0xFFFFDFB2),
    inversePrimary = Color(0xFF7E5700),
    secondary = Color(0xFFDCC6A1),
    onSecondary = Color(0xFF3C2F15),
    secondaryContainer = Color(0xFF453A25),
    onSecondaryContainer = Color(0xFFF8E2BD),
    tertiary = Color(0xFFB6C2FF),
    onTertiary = Color(0xFF1B2A62),
    tertiaryContainer = Color(0xFF33407A),
    onTertiaryContainer = Color(0xFFDDE1FF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF7A1B1B),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF12131A),
    onBackground = Color(0xFFE7E5ED),
    surface = Color(0xFF12131A),
    onSurface = Color(0xFFE7E5ED),
    surfaceVariant = Color(0xFF353847),
    onSurfaceVariant = Color(0xFFC5C5D4),
    surfaceTint = Color(0xFFFFC266),
    inverseSurface = Color(0xFFE7E5ED),
    inverseOnSurface = Color(0xFF2D2F3A),
    outline = Color(0xFF8E8FA0),
    outlineVariant = Color(0xFF404354),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF383B4A),
    surfaceDim = Color(0xFF12131A),
    surfaceContainerLowest = Color(0xFF0C0D13),
    surfaceContainerLow = Color(0xFF191B24),
    surfaceContainer = Color(0xFF1F212C),
    surfaceContainerHigh = Color(0xFF292B38),
    surfaceContainerHighest = Color(0xFF333645)
)

internal val PaperColors = lightColorScheme(
    primary = Color(0xFF2F3270),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDFE0FF),
    onPrimaryContainer = Color(0xFF14174A),
    inversePrimary = Color(0xFFBEC2FF),
    secondary = Color(0xFF7A5A1E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFE2AE),
    onSecondaryContainer = Color(0xFF2A1B00),
    tertiary = Color(0xFF8A5000),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDCBC),
    onTertiaryContainer = Color(0xFF2D1600),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFBF8F3),
    onBackground = Color(0xFF1C1B22),
    surface = Color(0xFFFBF8F3),
    onSurface = Color(0xFF1C1B22),
    surfaceVariant = Color(0xFFE4E1EA),
    onSurfaceVariant = Color(0xFF48465A),
    surfaceTint = Color(0xFF2F3270),
    inverseSurface = Color(0xFF31303A),
    inverseOnSurface = Color(0xFFF4EFF7),
    outline = Color(0xFF787588),
    outlineVariant = Color(0xFFCAC6D3),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFBF8F3),
    surfaceDim = Color(0xFFDCD8D8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F2EE),
    surfaceContainer = Color(0xFFF0ECE9),
    surfaceContainerHigh = Color(0xFFEAE6E5),
    surfaceContainerHighest = Color(0xFFE4E0E1)
)
