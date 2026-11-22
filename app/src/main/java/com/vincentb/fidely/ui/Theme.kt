package com.vincentb.fidely.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.vincentb.fidely.settings.ACCENT_TONES
import com.vincentb.fidely.settings.AccentColor
import com.vincentb.fidely.settings.AppSettings
import com.vincentb.fidely.settings.DEFAULT_ACCENT_TONE
import com.vincentb.fidely.settings.ThemeMode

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
    val onPrimary: Color = Color.White,
)

private fun AccentColor.palette(customColor: Int, tone: Int): Palette = when (this) {
    AccentColor.CUSTOM -> seedPalette(customColor)
    // « Couleurs du téléphone » indisponible (avant Android 12) : bleu Fidely.
    AccentColor.DYNAMIC, AccentColor.BLUE -> FidelyTones.Blue.palette(tone)
    AccentColor.GREEN -> FidelyTones.Green.palette(tone)
    // Le conteneur orange prend le ton 300 : le ton 200 se confond avec le fond crème.
    AccentColor.ORANGE -> FidelyTones.Orange.palette(tone, container = FidelyTones.Orange.t300)
    AccentColor.RED -> FidelyTones.Red.palette(tone)
}

/** Nuancier Fidely de l'accent, s'il en a un (vert, orange, rouge). */
val AccentColor.scale: TonalScale?
    get() = when (this) {
        AccentColor.BLUE -> FidelyTones.Blue
        AccentColor.GREEN -> FidelyTones.Green
        AccentColor.ORANGE -> FidelyTones.Orange
        AccentColor.RED -> FidelyTones.Red
        else -> null
    }

/**
 * Nuancier complet d'une couleur, du plus clair (50) au plus sombre (950).
 * Contrastes vérifiés : t700 avec texte blanc ≥ 4,5:1 ; t300 sur le fond sombre ≥ 9:1.
 */
class TonalScale(
    val t50: Color, val t100: Color, val t200: Color, val t300: Color, val t400: Color,
    val t500: Color, val t600: Color, val t700: Color, val t800: Color, val t900: Color,
    val t950: Color,
) {
    val tones: List<Color> get() = listOf(t50, t100, t200, t300, t400, t500, t600, t700, t800, t900, t950)

    companion object {
        /** Nom de chaque ton, dans l'ordre de [tones]. */
        val STEPS = listOf(50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 950)
    }
}

/**
 * Palette à partir du ton choisi (index dans [TonalScale.tones], 700 par défaut) :
 * en clair, ce ton ; en sombre, son symétrique dans le nuancier (700 → 300, 900 → 100).
 * Le texte posé sur la couleur principale est blanc ou très foncé, selon le plus lisible.
 */
private fun TonalScale.palette(tone: Int, container: Color = t200): Palette {
    val i = tone.coerceIn(ACCENT_TONES)
    val primary = tones[i]
    val darkPrimary = tones[10 - i]
    return Palette(
        primary = primary,
        onPrimary = readableOn(primary, t950),
        container = container,
        onContainer = t900,
        darkPrimary = darkPrimary,
        darkOnPrimary = readableOn(darkPrimary, t950),
        darkContainer = t800,
        darkOnContainer = t100,
    )
}

private fun readableOn(background: Color, darkInk: Color): Color =
    if (ColorUtils.calculateContrast(android.graphics.Color.WHITE, background.toArgb()) >= 4.5) Color.White else darkInk

/** Nuanciers d'accent accordés à l'identité Fidely (fond crème #FFF3E0). */
object FidelyTones {
    /** Bleu indigo qui descend jusqu'au bleu nuit du logo (t950 = #1B1646). */
    val Blue = TonalScale(
        Color(0xFFF3F5FC), Color(0xFFE4E9F8), Color(0xFFC9D3F1), Color(0xFFA3B4E6),
        Color(0xFF7A8FD6), Color(0xFF5A6EC4), Color(0xFF4555AC), Color(0xFF36438F),
        Color(0xFF2C3672), Color(0xFF242B5A), Color(0xFF1B1646),
    )

    /** Orange chaud construit autour du crème Fidely (t100 = #FFF3E0), vers le terracotta. */
    val Orange = TonalScale(
        Color(0xFFFFFAF2), Color(0xFFFFF3E0), Color(0xFFFFE3C2), Color(0xFFFFCB94),
        Color(0xFFFFAB5E), Color(0xFFF98B3A), Color(0xFFE86F22), Color(0xFFC25516),
        Color(0xFF9A4114), Color(0xFF733114), Color(0xFF401A0B),
    )

    /** Vert émeraude / sapin, dans la lignée du teal du logo (#0E5A52). */
    val Green = TonalScale(
        Color(0xFFEEF8F4), Color(0xFFD6EFE6), Color(0xFFAEDFCD), Color(0xFF7FC8AF),
        Color(0xFF4FAC8F), Color(0xFF2E9075), Color(0xFF1F755F), Color(0xFF155E4D),
        Color(0xFF124A3E), Color(0xFF103D34), Color(0xFF06221D),
    )

    /** Rouge corail chaud, dérivé du corail du logo (#FF6B4A). */
    val Red = TonalScale(
        Color(0xFFFFF4F0), Color(0xFFFFE6DE), Color(0xFFFFCCBD), Color(0xFFFFA791),
        Color(0xFFFF7B5E), Color(0xFFF5553A), Color(0xFFDE3B24), Color(0xFFB82D1B),
        Color(0xFF942719), Color(0xFF7A2419), Color(0xFF420E08),
    )
}

/** Couleur représentative d'un accent (pastilles de l'écran Paramètres). */
fun AccentColor.swatch(customColor: Int, tone: Int = DEFAULT_ACCENT_TONE): Color =
    if (this == AccentColor.CUSTOM) Color(customColor) else palette(customColor, tone).primary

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
            onPrimary = onPrimary,
            onSecondary = onPrimary,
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
        settings.accent.palette(settings.customColor, settings.accentTone).scheme(dark)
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
