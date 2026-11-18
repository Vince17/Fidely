package com.example.cartes.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.platform.LocalContext
import com.example.cartes.settings.AccentColor
import com.example.cartes.settings.AppSettings
import com.example.cartes.settings.ThemeMode

/** Formes plus arrondies, dans l'esprit de Material 3 Expressive (m3.material.io). */
private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Les couleurs dynamiques (Material You) n'existent qu'à partir d'Android 12. */
val dynamicColorAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Teintes d'une couleur d'accent, pour le thème clair et le thème sombre. */
private class Palette(
    val primary: Color,
    val container: Color,
    val onContainer: Color,
    val darkPrimary: Color,
    val darkOnPrimary: Color,
    val darkContainer: Color,
    val darkOnContainer: Color,
)

private fun AccentColor.palette(customColor: Int): Palette = when (this) {
    AccentColor.CUSTOM -> seedPalette(customColor)
    AccentColor.DYNAMIC, AccentColor.BLUE -> Palette(
        Color(0xFF1E3A8A), Color(0xFFDBEAFE), Color(0xFF1E3A8A),
        Color(0xFF93C5FD), Color(0xFF1E3A8A), Color(0xFF1E40AF), Color(0xFFDBEAFE),
    )
    AccentColor.GREEN -> Palette(
        Color(0xFF15803D), Color(0xFFDCFCE7), Color(0xFF14532D),
        Color(0xFF86EFAC), Color(0xFF14532D), Color(0xFF166534), Color(0xFFDCFCE7),
    )
    AccentColor.ORANGE -> Palette(
        Color(0xFFC2410C), Color(0xFFFFEDD5), Color(0xFF7C2D12),
        Color(0xFFFDBA74), Color(0xFF7C2D12), Color(0xFF9A3412), Color(0xFFFFEDD5),
    )
    AccentColor.RED -> Palette(
        Color(0xFFB91C1C), Color(0xFFFEE2E2), Color(0xFF7F1D1D),
        Color(0xFFFCA5A5), Color(0xFF7F1D1D), Color(0xFF991B1B), Color(0xFFFEE2E2),
    )
    AccentColor.PINK -> Palette(
        Color(0xFFBE185D), Color(0xFFFCE7F3), Color(0xFF831843),
        Color(0xFFF9A8D4), Color(0xFF831843), Color(0xFF9D174D), Color(0xFFFCE7F3),
    )
    AccentColor.PURPLE -> Palette(
        Color(0xFF6D28D9), Color(0xFFEDE9FE), Color(0xFF4C1D95),
        Color(0xFFC4B5FD), Color(0xFF4C1D95), Color(0xFF5B21B6), Color(0xFFEDE9FE),
    )
}

/** Couleur représentative d'un accent (pastilles de l'écran Paramètres). */
fun AccentColor.swatch(customColor: Int): Color =
    if (this == AccentColor.CUSTOM) Color(customColor) else palette(customColor).primary

private val DarkSurface = Color(0xFF141218).toArgb()

/**
 * Palette construite à partir d'une couleur libre. La couleur choisie est gardée telle quelle
 * si elle reste lisible ; sinon on l'assombrit (thème clair) ou l'éclaircit (thème sombre),
 * en conservant sa teinte et sa saturation.
 */
private fun seedPalette(seed: Int): Palette {
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(seed, it) }
    val hue = hsl[0]
    val sat = hsl[1]
    fun tone(lightness: Float, saturation: Float = sat) =
        ColorUtils.HSLToColor(floatArrayOf(hue, saturation.coerceIn(0f, 1f), lightness.coerceIn(0f, 1f)))

    var light = seed
    var l = hsl[2]
    while (ColorUtils.calculateContrast(android.graphics.Color.WHITE, light or 0xFF000000.toInt()) < 3.0 && l > 0.05f) {
        l -= 0.03f
        light = tone(l)
    }
    var dark = seed
    l = hsl[2]
    while (ColorUtils.calculateContrast(dark or 0xFF000000.toInt(), DarkSurface) < 4.5 && l < 0.95f) {
        l += 0.03f
        dark = tone(l)
    }
    return Palette(
        primary = Color(light),
        container = Color(tone(0.92f, sat * 0.8f)),
        onContainer = Color(tone(0.18f)),
        darkPrimary = Color(dark),
        darkOnPrimary = Color(tone(0.14f)),
        darkContainer = Color(tone(0.28f, sat * 0.8f)),
        darkOnContainer = Color(tone(0.90f)),
    )
}

private fun Palette.scheme(dark: Boolean): ColorScheme =
    if (dark) {
        darkColorScheme(
            primary = darkPrimary,
            onPrimary = darkOnPrimary,
            primaryContainer = darkContainer,
            onPrimaryContainer = darkOnContainer,
            secondary = darkPrimary,
            onSecondary = darkOnPrimary,
            secondaryContainer = darkContainer,
            onSecondaryContainer = darkOnContainer,
        )
    } else {
        lightColorScheme(
            primary = primary,
            primaryContainer = container,
            onPrimaryContainer = onContainer,
            secondary = primary,
            secondaryContainer = container,
            onSecondaryContainer = onContainer,
        )
    }

@Composable
fun AppSettings.isDarkTheme(): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun LoyaltyTheme(settings: AppSettings = AppSettings(), content: @Composable () -> Unit) {
    val dark = settings.isDarkTheme()
    val colors = if (settings.accent == AccentColor.DYNAMIC && dynamicColorAvailable) {
        val context = LocalContext.current
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        settings.accent.palette(settings.customColor).scheme(dark)
    }.withFidelySurfaces(dark)
    MaterialTheme(colorScheme = colors, shapes = ExpressiveShapes, content = content)
}

/** Couleurs de l'identité Fidely (logo). */
object FidelyColors {
    val Cream = Color(0xFFFFF3E0)
    val Navy = Color(0xFF1B1646)
    val Coral = Color(0xFFFF6B4A)
    val Amber = Color(0xFFFFB627)
    val Teal = Color(0xFF0E5A52)
}

/**
 * Fonds de l'application aux couleurs Fidely, quelle que soit la couleur d'accent :
 * crème en clair (texte bleu nuit, comme le logo), variante sombre et chaude du crème en sombre.
 */
private fun ColorScheme.withFidelySurfaces(dark: Boolean): ColorScheme =
    if (dark) {
        copy(
            background = Color(0xFF17130E),
            onBackground = Color(0xFFF5EBDD),
            surface = Color(0xFF17130E),
            onSurface = Color(0xFFF5EBDD),
            surfaceVariant = Color(0xFF3A3229),
            onSurfaceVariant = Color(0xFFD5C7B4),
            surfaceDim = Color(0xFF17130E),
            surfaceBright = Color(0xFF3F372E),
            surfaceContainerLowest = Color(0xFF110E0A),
            surfaceContainerLow = Color(0xFF1F1A14),
            surfaceContainer = Color(0xFF241E18),
            surfaceContainerHigh = Color(0xFF2E2720),
            surfaceContainerHighest = Color(0xFF3A3229),
            outlineVariant = Color(0xFF4F4538),
            inverseSurface = FidelyColors.Cream,
            inverseOnSurface = FidelyColors.Navy,
        )
    } else {
        copy(
            background = FidelyColors.Cream,
            onBackground = FidelyColors.Navy,
            surface = FidelyColors.Cream,
            onSurface = FidelyColors.Navy,
            surfaceVariant = Color(0xFFF0E2CC),
            onSurfaceVariant = Color(0xFF574E63),
            surfaceDim = Color(0xFFE8DAC4),
            surfaceBright = FidelyColors.Cream,
            surfaceContainerLowest = Color(0xFFFFFBF5),
            surfaceContainerLow = Color(0xFFFFF7EA),
            surfaceContainer = Color(0xFFFBEEDA),
            surfaceContainerHigh = Color(0xFFF6E8D2),
            surfaceContainerHighest = Color(0xFFF0E2CC),
            outlineVariant = Color(0xFFDDCDB6),
            inverseSurface = Color(0xFF2E2A3F),
            inverseOnSurface = FidelyColors.Cream,
        )
    }
