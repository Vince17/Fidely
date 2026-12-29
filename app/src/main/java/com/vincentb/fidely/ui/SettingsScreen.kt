package com.vincentb.fidely.ui

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vincentb.fidely.BuildConfig
import com.vincentb.fidely.CardsApp
import com.vincentb.fidely.R
import com.vincentb.fidely.data.CardRepository
import com.vincentb.fidely.settings.ACCENT_TONES
import com.vincentb.fidely.settings.AccentColor
import com.vincentb.fidely.settings.AppSettings
import com.vincentb.fidely.settings.HomeTab
import com.vincentb.fidely.settings.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Period

/** Résultat d'un export / import, affiché en bas de l'écran. */
sealed interface DataMessage {
    data class Exported(val count: Int) : DataMessage

    data object ExportFailed : DataMessage

    data class Imported(val result: CardRepository.ImportResult) : DataMessage

    data object ImportFailed : DataMessage

    data object ImportEmpty : DataMessage
}

/** Délai choisi mais pas encore enregistré : [count] cartes archivées l'ont déjà dépassé. */
class OverdueCards(val retention: Period, val count: Int)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val cardsApp = app as CardsApp
    private val repository = cardsApp.settings
    val settings = repository.settings

    fun update(transform: (AppSettings) -> AppSettings) = repository.update(transform)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _messages = Channel<DataMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun export(uri: Uri, headers: List<String>) = runBusy {
        val message = runCatching {
            val count = withContext(Dispatchers.IO) {
                cardsApp.contentResolver.openOutputStream(uri, "wt")
                    ?.use { cardsApp.repository.export(it, headers) }
                    ?: error("Flux indisponible")
            }
            DataMessage.Exported(count)
        }.getOrElse { DataMessage.ExportFailed }
        _messages.send(message)
    }

    fun import(uri: Uri) = runBusy {
        _messages.send(importCards(cardsApp, uri))
    }

    private val _overdue = MutableStateFlow<OverdueCards?>(null)
    val overdue: StateFlow<OverdueCards?> = _overdue.asStateFlow()

    /** Demande d'abord confirmation si des cartes devaient être supprimées tout de suite. */
    fun setArchiveRetention(retention: Period?) {
        viewModelScope.launch {
            val count = retention?.let { cardsApp.repository.countOverdue(it) } ?: 0
            if (retention != null && count > 0) {
                _overdue.value = OverdueCards(retention, count)
            } else {
                update { it.copy(archiveRetention = retention) }
            }
        }
    }

    fun confirmOverdue() {
        val retention = _overdue.value?.retention ?: return
        _overdue.value = null
        update { it.copy(archiveRetention = retention) }
        viewModelScope.launch { cardsApp.repository.deleteOverdue(retention) }
    }

    fun dismissOverdue() {
        _overdue.value = null
    }

    private fun runBusy(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                block()
            } finally {
                _busy.value = false
            }
        }
    }
}

/** Choix « cartes par ligne » : 0 = automatique. */
private val COLUMN_CHOICES = listOf(0, 1, 2, 3, 4)

/** Langues disponibles, chacune écrite dans sa propre langue. "" = langue du système. */
private val LANGUAGES = listOf(
    "fr" to "Français",
    "en" to "English"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onWidgetSettings: (temporary: Boolean) -> Unit,
    onAbout: () -> Unit,
    viewModel: SettingsViewModel = viewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val update = viewModel::update
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }

    var showColorPicker by rememberSaveable { mutableStateOf(false) }
    var showLanguages by rememberSaveable { mutableStateOf(false) }
    var showRetention by rememberSaveable { mutableStateOf(false) }
    val overdue by viewModel.overdue.collectAsStateWithLifecycle()

    val headers = listOf(
        stringResource(R.string.csv_header_name),
        stringResource(R.string.csv_header_number),
        stringResource(R.string.csv_header_format),
        stringResource(R.string.csv_header_type),
        stringResource(R.string.csv_header_total),
        stringResource(R.string.csv_header_remaining),
        stringResource(R.string.csv_header_expiry),
        stringResource(R.string.csv_header_archived),
        stringResource(R.string.csv_header_currency),
        stringResource(R.string.csv_header_custom_type),
        stringResource(R.string.csv_header_pinned),
        stringResource(R.string.csv_header_created),
        stringResource(R.string.csv_header_use_count),
        stringResource(R.string.csv_header_last_used),
        stringResource(R.string.csv_header_keep_expired),
        stringResource(R.string.csv_header_logo),
        stringResource(R.string.csv_header_uses),
        stringResource(R.string.csv_header_description),
        stringResource(R.string.csv_header_tickets)
    )
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> if (uri != null) viewModel.export(uri, headers) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.import(uri) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbar.showSnackbar(message.text(resources))
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            // ---------- Apparence
            SectionTitle(stringResource(R.string.section_appearance))

            SettingLabel(stringResource(R.string.theme))
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = { update { it.copy(themeMode = mode) } },
                        shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size)
                    ) { Text(stringResource(mode.label)) }
                }
            }

            val accents = AccentColor.entries.filter { it != AccentColor.DYNAMIC || dynamicColorAvailable }
            // Sans couleurs dynamiques, « Couleurs du téléphone » revient au bleu.
            val currentAccent = settings.accent.takeIf { it in accents } ?: AccentColor.BLUE
            SettingLabel(stringResource(R.string.color), supporting = stringResource(currentAccent.label))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                accents.forEach { accent ->
                    ColorSwatch(
                        accent = accent,
                        customColor = settings.customColor,
                        tone = settings.accentTone,
                        selected = currentAccent == accent,
                        onClick = {
                            if (accent == AccentColor.CUSTOM) {
                                showColorPicker = true
                            } else {
                                update { it.copy(accent = accent) }
                            }
                        }
                    )
                }
            }

            // ---------- Nuance (nuancier Fidely : bleu, vert, orange, rouge)
            currentAccent.scale?.let { scale ->
                SettingLabel(
                    stringResource(R.string.accent_tone),
                    supporting = stringResource(R.string.accent_tone_value, TonalScale.STEPS[settings.accentTone])
                )
                // Le nuancier complet, du plus clair au plus foncé ; les tons sélectionnables sont en dessous.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                ) {
                    scale.tones.forEach {
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(it)
                        )
                    }
                }
                ToneSlider(
                    scale = scale,
                    tone = settings.accentTone,
                    onToneChange = { index -> update { it.copy(accentTone = index) } }
                )
            }

            // ---------- Langue
            HorizontalDivider(Modifier.padding(top = 24.dp))
            SectionTitle(stringResource(R.string.section_language))
            val currentLanguage = remember {
                AppCompatDelegate.getApplicationLocales().get(0)?.language.orEmpty()
            }
            ClickableRow(
                title = LANGUAGES.firstOrNull { it.first == currentLanguage }?.second
                    ?: stringResource(R.string.language_system),
                supporting = stringResource(R.string.language_hint),
                onClick = { showLanguages = true }
            )

            // ---------- Accueil
            HorizontalDivider(Modifier.padding(top = 8.dp))
            SectionTitle(stringResource(R.string.section_home))

            SettingLabel(stringResource(R.string.home_tab), supporting = stringResource(R.string.home_tab_hint))
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                HomeTab.entries.forEachIndexed { index, tab ->
                    SegmentedButton(
                        selected = settings.homeTab == tab,
                        onClick = { update { it.copy(homeTab = tab) } },
                        shape = SegmentedButtonDefaults.itemShape(index, HomeTab.entries.size),
                        icon = {}
                    ) { Text(stringResource(tab.label), maxLines = 1) }
                }
            }

            SettingLabel(stringResource(R.string.columns), supporting = stringResource(R.string.columns_hint))
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                COLUMN_CHOICES.forEachIndexed { index, value ->
                    SegmentedButton(
                        selected = settings.columns == value,
                        onClick = { update { it.copy(columns = value) } },
                        shape = SegmentedButtonDefaults.itemShape(index, COLUMN_CHOICES.size),
                        icon = {}
                    ) { Text(if (value == 0) stringResource(R.string.columns_auto) else value.toString()) }
                }
            }

            SwitchRow(
                title = stringResource(R.string.show_names),
                supporting = stringResource(R.string.show_names_hint),
                checked = settings.showCardNames,
                onChange = { v -> update { it.copy(showCardNames = v) } }
            )

            // ---------- Carte affichée
            HorizontalDivider(Modifier.padding(top = 8.dp))
            SectionTitle(stringResource(R.string.section_card))

            SwitchRow(
                title = stringResource(R.string.brightness),
                supporting = stringResource(R.string.brightness_hint),
                checked = settings.maxBrightness,
                onChange = { v -> update { it.copy(maxBrightness = v) } }
            )
            SwitchRow(
                title = stringResource(R.string.logo_background),
                supporting = stringResource(R.string.logo_background_hint),
                checked = settings.logoBackground,
                onChange = { v -> update { it.copy(logoBackground = v) } }
            )
            SwitchRow(
                title = stringResource(R.string.landscape_fullscreen),
                supporting = stringResource(R.string.landscape_fullscreen_hint),
                checked = settings.landscapeFullscreen,
                onChange = { v -> update { it.copy(landscapeFullscreen = v) } }
            )

            // ---------- Cartes archivées
            HorizontalDivider(Modifier.padding(top = 8.dp))
            SectionTitle(stringResource(R.string.section_archive))
            ClickableRow(
                title = stringResource(R.string.archive_retention),
                supporting = settings.archiveRetention
                    ?.let { stringResource(R.string.archive_retention_after, retentionText(it, resources)) }
                    ?: stringResource(R.string.archive_retention_never),
                onClick = { showRetention = true }
            )

            // ---------- Widgets
            HorizontalDivider(Modifier.padding(top = 8.dp))
            SectionTitle(stringResource(R.string.section_widget))
            ClickableRow(
                title = stringResource(R.string.widget_settings_loyalty),
                supporting = stringResource(R.string.widget_settings_loyalty_hint),
                opensPage = true,
                onClick = { onWidgetSettings(false) }
            )
            ClickableRow(
                title = stringResource(R.string.widget_settings_temporary),
                supporting = stringResource(R.string.widget_settings_temporary_hint),
                opensPage = true,
                onClick = { onWidgetSettings(true) }
            )

            // ---------- Données
            HorizontalDivider(Modifier.padding(top = 8.dp))
            SectionTitle(stringResource(R.string.section_data))
            if (busy) {
                LinearProgressIndicator(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )
            }

            ClickableRow(
                title = stringResource(R.string.export_cards),
                supporting = stringResource(R.string.export_cards_hint),
                enabled = !busy,
                onClick = { exportLauncher.launch("fidely-${LocalDate.now()}.zip") }
            )
            ClickableRow(
                title = stringResource(R.string.import_cards),
                supporting = stringResource(R.string.import_cards_hint),
                enabled = !busy,
                onClick = {
                    importLauncher.launch(IMPORT_MIME_TYPES)
                }
            )

            // ---------- À propos
            HorizontalDivider(Modifier.padding(top = 8.dp))
            SectionTitle(stringResource(R.string.about))
            ClickableRow(
                title = stringResource(R.string.about_app),
                supporting = stringResource(R.string.about_app_hint),
                opensPage = true,
                onClick = onAbout
            )

            Text(
                stringResource(R.string.version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp)
            )
        }
    }

    if (showColorPicker) {
        ColorPickerDialog(
            initial = settings.customColor,
            onDismiss = { showColorPicker = false },
            onConfirm = { color ->
                showColorPicker = false
                update { it.copy(accent = AccentColor.CUSTOM, customColor = color) }
            }
        )
    }

    if (showRetention) {
        ArchiveRetentionDialog(
            current = settings.archiveRetention,
            onDismiss = { showRetention = false },
            onConfirm = { retention ->
                showRetention = false
                viewModel.setArchiveRetention(retention)
            }
        )
    }

    overdue?.let {
        OverdueCardsDialog(it.count, onDismiss = viewModel::dismissOverdue, onConfirm = viewModel::confirmOverdue)
    }

    if (showLanguages) {
        LanguageDialog(
            current = remember { AppCompatDelegate.getApplicationLocales().get(0)?.language.orEmpty() },
            onDismiss = { showLanguages = false },
            onSelect = { tag ->
                showLanguages = false
                // Android recrée l'activité avec la nouvelle langue (et la mémorise).
                AppCompatDelegate.setApplicationLocales(
                    if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
                )
            }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
    )
}

@Composable
private fun SettingLabel(title: String, supporting: String? = null) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (supporting != null) {
            Text(
                supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Ligne cliquable ; [opensPage] ajoute une flèche pour montrer qu'elle mène à une autre page. */
@Composable
private fun ClickableRow(
    title: String,
    supporting: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    opensPage: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (opensPage) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SwitchRow(title: String, supporting: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ColorSwatch(accent: AccentColor, customColor: Int, tone: Int, selected: Boolean, onClick: () -> Unit) {
    val fill = if (accent == AccentColor.DYNAMIC) {
        Brush.sweepGradient(
            listOf(
                FidelyTones.Blue.t700,
                FidelyTones.Green.t700,
                FidelyTones.Orange.t700,
                FidelyTones.Red.t700,
                FidelyTones.Blue.t700
            )
        )
    } else {
        val c = accent.swatch(customColor, tone)
        Brush.linearGradient(listOf(c, c))
    }
    val label = stringResource(if (accent == AccentColor.CUSTOM) R.string.accent_custom_pick else accent.label)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(fill)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics {
                contentDescription = label
                this.selected = selected
            },
        contentAlignment = Alignment.Center
    ) {
        when {
            selected -> Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White)
            accent == AccentColor.CUSTOM -> Icon(Icons.Filled.Edit, contentDescription = null, tint = Color.White)
        }
    }
}

/**
 * Curseur de nuance : la piste montre les tons proposés ([ACCENT_TONES]) en dégradé,
 * chaque cran correspond à un ton, dont le numéro est écrit en dessous.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToneSlider(scale: TonalScale, tone: Int, onToneChange: (Int) -> Unit) {
    val first = ACCENT_TONES.first
    val count = ACCENT_TONES.count()
    val choices = ACCENT_TONES.map { scale.tones[it] }
    val toneLabel = stringResource(R.string.accent_tone_value, TonalScale.STEPS[tone])
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp)
    ) {
        ValueSlider(
            value = (tone - first).toFloat(),
            valueRange = 0f..(count - 1).toFloat(),
            steps = count - 2,
            onValueChange = { v -> onToneChange(first + kotlin.math.round(v).toInt()) },
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.onSurface,
                activeTickColor = Color.White.copy(alpha = 0.7f),
                inactiveTickColor = Color.White.copy(alpha = 0.7f)
            ),
            track = { _: SliderState ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(16.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Brush.horizontalGradient(choices))
                )
            },
            modifier = Modifier.semantics {
                stateDescription = toneLabel
            }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            ACCENT_TONES.forEach { index ->
                val selected = index == tone
                Text(
                    TonalScale.STEPS[index].toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

@Composable
private fun LanguageDialog(current: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val options = listOf("" to stringResource(R.string.language_system)) + LANGUAGES
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.section_language)) },
        text = {
            Column {
                options.forEach { (tag, name) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = tag == current,
                                role = Role.RadioButton
                            ) { onSelect(tag) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = tag == current, onClick = null)
                        Text(name, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** Sélecteur de couleur libre : teinte / saturation / luminosité, ou code hexadécimal. */
@Composable
internal fun ColorPickerDialog(initial: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial, it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    val color = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value))
    var hex by remember { mutableStateOf(toHex(initial)) }

    fun fromSliders(h: Float = hue, s: Float = saturation, v: Float = value) {
        hue = h
        saturation = s
        value = v
        hex = toHex(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.color_picker_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(color))
                )
                GradientSlider(
                    label = stringResource(R.string.color_hue),
                    value = hue,
                    range = 0f..360f,
                    brush = Brush.horizontalGradient(
                        (0..6).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }
                    ),
                    onChange = { fromSliders(h = it) }
                )
                GradientSlider(
                    label = stringResource(R.string.color_saturation),
                    value = saturation,
                    range = 0f..1f,
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0f, value))),
                            Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, value)))
                        )
                    ),
                    onChange = { fromSliders(s = it) }
                )
                GradientSlider(
                    label = stringResource(R.string.color_brightness),
                    value = value,
                    range = 0f..1f,
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color.Black,
                            Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, 1f)))
                        )
                    ),
                    onChange = { fromSliders(v = it) }
                )
                OutlinedTextField(
                    value = hex,
                    onValueChange = { input ->
                        hex = input
                        parseHex(input)?.let { parsed ->
                            val out = FloatArray(3)
                            android.graphics.Color.colorToHSV(parsed, out)
                            hue = out[0]
                            saturation = out[1]
                            value = out[2]
                        }
                    },
                    label = { Text(stringResource(R.string.color_hex)) },
                    isError = parseHex(hex) == null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(color) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun GradientSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    brush: Brush,
    onChange: (Float) -> Unit
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Box(
            Modifier
                .padding(top = 4.dp)
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(brush)
        )
        ValueSlider(value = value, onValueChange = onChange, valueRange = range)
    }
}

private fun toHex(color: Int): String = "#%06X".format(color and 0xFFFFFF)

private fun parseHex(input: String): Int? {
    val digits = input.trim().removePrefix("#")
    if (digits.length != 6 || !digits.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return (digits.toLong(16).toInt()) or 0xFF000000.toInt()
}
