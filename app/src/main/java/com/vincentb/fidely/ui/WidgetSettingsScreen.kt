package com.vincentb.fidely.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vincentb.fidely.R
import com.vincentb.fidely.logo.LogoColors
import com.vincentb.fidely.settings.CardSort
import com.vincentb.fidely.settings.WIDGET_MAX_COLUMNS
import com.vincentb.fidely.settings.WIDGET_MIN_COLUMNS
import kotlin.math.roundToInt

/** Couleurs de fond proposées pour le widget ; la dernière pastille ouvre le sélecteur libre. */
private val WIDGET_COLORS: List<Pair<Int, Int>> = listOf(
    0xFFFFF3E0.toInt() to R.string.widget_color_cream, // crème Fidely (fond de l'application)
    0xFFFFCB94.toInt() to R.string.widget_color_apricot, // orange 300 du nuancier
    0xFFC25516.toInt() to R.string.widget_color_terracotta, // orange 700 du nuancier
    0xFF241E18.toInt() to R.string.widget_color_night // fond du thème sombre
)

private val WIDGET_COLUMNS = (WIDGET_MIN_COLUMNS..WIDGET_MAX_COLUMNS).toList()
private val WIDGET_MAX_CARDS = listOf(0, 5, 10, 15, 20)

/**
 * Réglages du widget d'écran d'accueil : couleur et opacité du fond, cartes par ligne, nombre de cartes.
 * Utilisé par l'écran de configuration du widget et depuis les Paramètres de l'application.
 * Les changements sont enregistrés immédiatement ; les widgets se mettent à jour d'eux-mêmes.
 *
 * @param temporary réglages du widget des cartes temporaires, une liste sans colonnes ni tri
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetSettingsScreen(onDone: () -> Unit, temporary: Boolean = false, viewModel: SettingsViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val update = viewModel::update
    var showColorPicker by rememberSaveable { mutableStateOf(false) }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                scrollBehavior = scrollBehavior,
                title = {
                    Text(
                        stringResource(
                            if (temporary) R.string.widget_settings_temporary else R.string.widget_settings_loyalty
                        )
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onDone) {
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.widget_preview), style = MaterialTheme.typography.titleSmall)
            WidgetPreview(
                color = settings.widgetColor,
                opacity = settings.widgetOpacity,
                columns = settings.widgetColumns,
                showNames = settings.widgetShowNames,
                brandColors = settings.logoBackground,
                temporary = temporary
            )

            // ---------- Couleur du fond
            Text(stringResource(R.string.widget_bg_color), style = MaterialTheme.typography.bodyLarge)
            val isPreset = WIDGET_COLORS.any { it.first == settings.widgetColor }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                WIDGET_COLORS.forEach { (color, label) ->
                    WidgetColorSwatch(
                        color = color,
                        label = label,
                        selected = settings.widgetColor == color,
                        onClick = { update { it.copy(widgetColor = color) } }
                    )
                }
                WidgetColorSwatch(
                    color = if (isPreset) null else settings.widgetColor,
                    label = R.string.accent_custom_pick,
                    selected = !isPreset,
                    onClick = { showColorPicker = true }
                )
            }

            // ---------- Opacité
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.widget_opacity),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    stringResource(R.string.widget_opacity_value, (settings.widgetOpacity * 100).roundToInt()),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            ValueSlider(
                value = settings.widgetOpacity,
                onValueChange = { v -> update { it.copy(widgetOpacity = (v * 20).roundToInt() / 20f) } },
                valueRange = 0f..1f
            )

            // ---------- Cartes par ligne
            if (!temporary) {
                Text(stringResource(R.string.columns), style = MaterialTheme.typography.bodyLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    WIDGET_COLUMNS.forEachIndexed { index, value ->
                        SegmentedButton(
                            selected = settings.widgetColumns == value,
                            onClick = { update { it.copy(widgetColumns = value) } },
                            shape = SegmentedButtonDefaults.itemShape(index, WIDGET_COLUMNS.size),
                            icon = {}
                        ) { Text(value.toString()) }
                    }
                }
            }

            // ---------- Nombre de cartes
            Text(stringResource(R.string.widget_max_cards), style = MaterialTheme.typography.bodyLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                WIDGET_MAX_CARDS.forEachIndexed { index, value ->
                    SegmentedButton(
                        selected = settings.widgetMaxCards == value,
                        onClick = { update { it.copy(widgetMaxCards = value) } },
                        shape = SegmentedButtonDefaults.itemShape(index, WIDGET_MAX_CARDS.size),
                        icon = {}
                    ) { Text(if (value == 0) stringResource(R.string.widget_max_all) else value.toString()) }
                }
            }

            // ---------- Tri
            if (!temporary) {
                Text(stringResource(R.string.widget_sort), style = MaterialTheme.typography.bodyLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    CardSort.entries.forEachIndexed { index, sort ->
                        SegmentedButton(
                            selected = settings.widgetSort == sort,
                            onClick = { update { it.copy(widgetSort = sort) } },
                            shape = SegmentedButtonDefaults.itemShape(index, CardSort.entries.size),
                            icon = {}
                        ) { Text(stringResource(sort.label), maxLines = 1) }
                    }
                }
            }

            // ---------- Nom des enseignes
            if (!temporary) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = settings.widgetShowNames,
                            role = Role.Switch,
                            onValueChange = { v -> update { it.copy(widgetShowNames = v) } }
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.widget_show_names),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = settings.widgetShowNames, onCheckedChange = null)
                }
            }

            Text(
                stringResource(R.string.widget_brand_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                stringResource(R.string.widget_shared_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Text(stringResource(R.string.done))
            }
        }
    }

    if (showColorPicker) {
        ColorPickerDialog(
            initial = settings.widgetColor,
            onDismiss = { showColorPicker = false },
            onConfirm = { color ->
                showColorPicker = false
                update { it.copy(widgetColor = color) }
            }
        )
    }
}

/** Enseignes fictives de l'aperçu : nom et couleur. */
private val PREVIEW_CARDS = listOf(
    "Boulangerie" to 0xFFC25516.toInt(),
    "Sport" to 0xFF36438F.toInt(),
    "Librairie" to 0xFFB82D1B.toInt(),
    "Jardin" to 0xFF155E4D.toInt(),
    "Beauté" to 0xFFBE185D.toInt(),
    "Bricolage" to 0xFF6D28D9.toInt(),
    "Primeur" to 0xFF4D7C0F.toInt(),
    "Ciné" to 0xFF0E7490.toInt(),
    "Opticien" to 0xFF36438F.toInt(),
    "Pharmacie" to 0xFF155E4D.toInt()
)

private class PreviewTicket(
    @param:StringRes val name: Int,
    @param:StringRes val details: Int,
    @param:StringRes val balance: Int?,
    val color: Int
)

/** Les mêmes que dans l'aperçu de la liste des widgets (`layout/widget_preview_temporary.xml`). */
private val PREVIEW_TICKETS = listOf(
    PreviewTicket(R.string.preview_cinema, R.string.type_cinema, R.string.preview_entries, 0xFF6D28D9.toInt()),
    PreviewTicket(R.string.preview_bookshop, R.string.type_gift, R.string.preview_amount, 0xFF0E7490.toInt()),
    PreviewTicket(R.string.preview_museum, R.string.type_museum, null, 0xFFB82D1B.toInt())
)

@Composable
private fun TicketPreview(ticket: PreviewTicket, brandColors: Boolean) {
    val name = stringResource(ticket.name)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(3.dp)
            .height(54.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFFFFBF6))
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(66.dp)
                .fillMaxHeight()
                .background(if (brandColors) Color(ticket.color) else Color(0xFFE6E6EA))
                .padding(6.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White)
        ) {
            Text(
                initialsOf(name),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = Color(ticket.color)
            )
        }
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 10.dp)
        ) {
            Text(name, style = MaterialTheme.typography.titleSmall, color = Color(0xFF1B1646), maxLines = 1)
            Text(
                stringResource(ticket.details),
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF5B5670),
                maxLines = 1
            )
        }
        ticket.balance?.let {
            Text(
                stringResource(it),
                style = MaterialTheme.typography.titleSmall,
                color = Color(0xFF1B1646),
                modifier = Modifier.padding(end = 12.dp)
            )
        }
    }
}

/** Aperçu du widget posé sur un fond d'écran, avec le même dessin de carte que le vrai widget. */
@Composable
private fun WidgetPreview(
    color: Int,
    opacity: Float,
    columns: Int,
    showNames: Boolean,
    brandColors: Boolean,
    temporary: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            // Faux fond d'écran, pour juger de la transparence.
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF3B82F6),
                        Color(0xFFF59E0B),
                        Color(0xFF10B981)
                    )
                )
            )
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(color).copy(alpha = opacity))
                .padding(6.dp)
        ) {
            if (temporary) {
                PREVIEW_TICKETS.forEach { TicketPreview(it, brandColors) }
                return@Column
            }
            PREVIEW_CARDS.take(columns * 2).chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { (name, brand) ->
                        Box(
                            Modifier
                                .weight(1f)
                                .padding(3.dp)
                        ) {
                            WalletCard(
                                name = name,
                                brandColor = if (brandColors) brand else null,
                                showName = showNames,
                                onClick = null,
                                compact = true
                            ) { logoModifier ->
                                Box(logoModifier, contentAlignment = Alignment.Center) {
                                    Text(
                                        initialsOf(name),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Black,
                                        color = Color(brand)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetColorSwatch(color: Int?, @StringRes label: Int, selected: Boolean, onClick: () -> Unit) {
    val description = stringResource(label)
    val fill = if (color == null) {
        Brush.sweepGradient(
            listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
        )
    } else {
        Brush.linearGradient(listOf(Color(color), Color(color)))
    }
    val iconTint = if (color != null && LogoColors.isLight(color)) Color.Black else Color.White
    Box(
        modifier = Modifier
            .size(44.dp)
            .aspectRatio(1f)
            .clip(CircleShape)
            .background(fill)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics {
                contentDescription = description
                this.selected = selected
            },
        contentAlignment = Alignment.Center
    ) {
        when {
            selected -> Icon(Icons.Filled.Check, contentDescription = null, tint = iconTint)
            color == null -> Icon(Icons.Filled.Edit, contentDescription = null, tint = Color.White)
        }
    }
}
