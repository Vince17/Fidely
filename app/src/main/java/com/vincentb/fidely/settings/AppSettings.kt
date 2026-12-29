package com.vincentb.fidely.settings

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.vincentb.fidely.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Period

enum class ThemeMode(@StringRes val label: Int) {
    SYSTEM(R.string.theme_system),
    LIGHT(R.string.theme_light),
    DARK(R.string.theme_dark)
}

/**
 * Couleur principale de l'application.
 * [DYNAMIC] = couleurs du fond d'écran (Android 12+), [CUSTOM] = couleur choisie librement ([AppSettings.customColor]).
 */
enum class AccentColor(@StringRes val label: Int) {
    DYNAMIC(R.string.accent_dynamic),
    BLUE(R.string.accent_blue),
    GREEN(R.string.accent_green),
    ORANGE(R.string.accent_orange),
    RED(R.string.accent_red),
    CUSTOM(R.string.accent_custom)
}

enum class CardSort(@StringRes val label: Int, @DrawableRes val icon: Int) {
    ALPHABETICAL(R.string.sort_alphabetical, R.drawable.ic_sort_alphabetical),
    FREQUENT(R.string.sort_frequent, R.drawable.ic_sort_frequent),
    RECENT(R.string.sort_recent, R.drawable.ic_sort_recent)
}

/** Onglets de l'accueil. Les noms sont enregistrés dans les préférences. */
enum class HomeTab(@StringRes val label: Int) {
    ALL(R.string.tab_all),
    LOYALTY(R.string.tab_loyalty),
    TEMPORARY(R.string.tab_temporary)
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: AccentColor = AccentColor.DYNAMIC,
    /** Couleur personnalisée (ARGB), utilisée quand [accent] vaut [AccentColor.CUSTOM]. */
    val customColor: Int = 0xFF0E7490.toInt(),
    /** Nuance choisie dans le nuancier Fidely (vert, orange, rouge) : index du ton, voir [ACCENT_TONES]. */
    val accentTone: Int = DEFAULT_ACCENT_TONE,
    /** Onglet affiché à l'ouverture de l'accueil. */
    val homeTab: HomeTab = HomeTab.ALL,
    /** Nombre de cartes par ligne sur l'accueil ; 0 = automatique selon la largeur de l'écran. */
    val columns: Int = 0,
    val showCardNames: Boolean = true,
    /** Luminosité au maximum sur l'écran d'une carte (aide la lecture en caisse). */
    val maxBrightness: Boolean = true,
    /** Fond de l'écran d'une carte coloré selon la couleur dominante de son logo. */
    val logoBackground: Boolean = true,
    /** Tourner le téléphone (paysage) affiche le code seul, en plein écran. */
    val landscapeFullscreen: Boolean = true,
    val sort: CardSort = CardSort.ALPHABETICAL,
    /** Délai entre l'archivage d'une carte et sa suppression définitive ; null = jamais supprimée. */
    val archiveRetention: Period? = null,

    // ----- Widget d'écran d'accueil (communs à tous les widgets posés)
    /** Couleur du fond du widget (RVB, l'opacité est à part). */
    val widgetColor: Int = 0xFF241E18.toInt(),
    /** Opacité du fond du widget, de 0 (transparent) à 1 (opaque). */
    val widgetOpacity: Float = 0.8f,
    /** Cartes par ligne dans le widget : 3 à 5 (au-delà, les cartes deviennent illisibles). */
    val widgetColumns: Int = 4,
    /** Nombre maximum de cartes affichées dans le widget (0 = toutes). */
    val widgetMaxCards: Int = 0,
    /** Ordre des cartes dans le widget, indépendant de celui de l'accueil. */
    val widgetSort: CardSort = CardSort.FREQUENT,
    /** Nom de l'enseigne écrit sur chaque carte du widget. */
    val widgetShowNames: Boolean = true
)

/** Tons du nuancier proposés comme couleur principale (index 6 à 9 = tons 600 à 900). */
val ACCENT_TONES = 6..9
const val DEFAULT_ACCENT_TONE = 7

const val WIDGET_MIN_COLUMNS = 3
const val WIDGET_MAX_COLUMNS = 5

/** Paramètres de l'application, enregistrés dans les SharedPreferences et observables. */
class SettingsRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        prefs.edit {
            putString(KEY_THEME, updated.themeMode.name)
            putString(KEY_ACCENT, updated.accent.name)
            putInt(KEY_CUSTOM_COLOR, updated.customColor)
            putInt(KEY_ACCENT_TONE, updated.accentTone)
            putString(KEY_HOME_TAB, updated.homeTab.name)
            putInt(KEY_COLUMNS, updated.columns)
            putBoolean(KEY_NAMES, updated.showCardNames)
            putBoolean(KEY_BRIGHTNESS, updated.maxBrightness)
            putBoolean(KEY_LOGO_BG, updated.logoBackground)
            putBoolean(KEY_LANDSCAPE_FULLSCREEN, updated.landscapeFullscreen)
            putString(KEY_SORT, updated.sort.name)
            putString(KEY_ARCHIVE_RETENTION, updated.archiveRetention?.toString())
            putInt(KEY_WIDGET_COLOR, updated.widgetColor)
            putFloat(KEY_WIDGET_OPACITY, updated.widgetOpacity)
            putInt(KEY_WIDGET_COLUMNS, updated.widgetColumns)
            putInt(KEY_WIDGET_MAX, updated.widgetMaxCards)
            putString(KEY_WIDGET_SORT, updated.widgetSort.name)
            putBoolean(KEY_WIDGET_NAMES, updated.widgetShowNames)
        }
        _settings.value = updated
    }

    private fun read(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            themeMode = enumOrDefault(prefs.getString(KEY_THEME, null), defaults.themeMode),
            // « TEAL » (turquoise) a été retiré car trop proche du vert.
            accent = prefs.getString(KEY_ACCENT, null)
                .let { if (it == "TEAL") AccentColor.GREEN.name else it }
                .let { enumOrDefault(it, defaults.accent) },
            customColor = prefs.getInt(KEY_CUSTOM_COLOR, defaults.customColor),
            accentTone = prefs.getInt(KEY_ACCENT_TONE, defaults.accentTone)
                .let { if (it in ACCENT_TONES) it else DEFAULT_ACCENT_TONE },
            homeTab = enumOrDefault(prefs.getString(KEY_HOME_TAB, null), defaults.homeTab),
            columns = prefs.getInt(KEY_COLUMNS, defaults.columns),
            showCardNames = prefs.getBoolean(KEY_NAMES, defaults.showCardNames),
            maxBrightness = prefs.getBoolean(KEY_BRIGHTNESS, defaults.maxBrightness),
            logoBackground = prefs.getBoolean(KEY_LOGO_BG, defaults.logoBackground),
            landscapeFullscreen = prefs.getBoolean(KEY_LANDSCAPE_FULLSCREEN, defaults.landscapeFullscreen),
            sort = enumOrDefault(prefs.getString(KEY_SORT, null), defaults.sort),
            archiveRetention = prefs.getString(KEY_ARCHIVE_RETENTION, null)
                ?.let { runCatching { Period.parse(it) }.getOrNull() }
                ?.takeUnless { it.isZero || it.isNegative },
            widgetColor = prefs.getInt(KEY_WIDGET_COLOR, defaults.widgetColor),
            widgetOpacity = prefs.getFloat(KEY_WIDGET_OPACITY, defaults.widgetOpacity),
            widgetColumns = prefs.getInt(KEY_WIDGET_COLUMNS, defaults.widgetColumns)
                .coerceIn(WIDGET_MIN_COLUMNS, WIDGET_MAX_COLUMNS),
            widgetMaxCards = prefs.getInt(KEY_WIDGET_MAX, defaults.widgetMaxCards),
            widgetSort = enumOrDefault(prefs.getString(KEY_WIDGET_SORT, null), defaults.widgetSort),
            widgetShowNames = prefs.getBoolean(KEY_WIDGET_NAMES, defaults.widgetShowNames)
        )
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_ACCENT = "accent"
        const val KEY_CUSTOM_COLOR = "custom_color"
        const val KEY_ACCENT_TONE = "accent_tone"
        const val KEY_LOGO_BG = "logo_background"
        const val KEY_LANDSCAPE_FULLSCREEN = "landscape_fullscreen"
        const val KEY_HOME_TAB = "home_tab"
        const val KEY_COLUMNS = "columns"
        const val KEY_NAMES = "show_names"
        const val KEY_BRIGHTNESS = "max_brightness"
        const val KEY_SORT = "sort"
        const val KEY_ARCHIVE_RETENTION = "archive_retention"
        const val KEY_WIDGET_COLOR = "widget_color"
        const val KEY_WIDGET_OPACITY = "widget_opacity"
        const val KEY_WIDGET_COLUMNS = "widget_columns"
        const val KEY_WIDGET_MAX = "widget_max_cards"
        const val KEY_WIDGET_SORT = "widget_sort"
        const val KEY_WIDGET_NAMES = "widget_show_names"
    }
}
