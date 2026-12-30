package com.vincentb.fidely.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vincentb.fidely.R
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.data.hasTickets
import com.vincentb.fidely.data.isTemporary

/** Modale commune à toute l'application : une feuille qui monte du bas, titre en tête et boutons à la fin. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FidelySheet(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    leading: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                leading?.invoke()
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() }
                    )
                    if (subtitle != null) SheetText(subtitle)
                }
            }
            content()
        }
    }
}

@Composable
fun SheetText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** Logo de la carte concernée, en tête de feuille. */
@Composable
fun SheetLogo(card: LoyaltyCard) {
    LogoImage(
        card,
        Modifier
            .size(68.dp, 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .padding(6.dp)
    )
}

/** Bloc qui regroupe des informations sur un fond légèrement détaché de la feuille. */
@Composable
fun SheetPanel(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), content = content)
    }
}

/**
 * Boutons d'une feuille, sur toute la largeur : l'action, puis de quoi renoncer.
 *
 * @param destructive action en rouge, pour ce qui ne peut pas être annulé
 */
@Composable
fun SheetActions(
    confirm: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onConfirm,
            enabled = enabled,
            colors = if (destructive) {
                ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            } else {
                ButtonDefaults.buttonColors()
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
        ) { Text(confirm) }
        SheetSecondaryButton(stringResource(R.string.cancel), onCancel)
    }
}

@Composable
fun SheetSecondaryButton(text: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) { Text(text) }
}

/** Une option parmi plusieurs ; celle qui est choisie est colorée et cochée. */
@Composable
fun SheetChoice(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val content = if (selected) colors.onPrimaryContainer else colors.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.primaryContainer else colors.surfaceContainerHigh)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 50.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = content, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = content)
    }
}

/** Corbeille en tête de feuille, quand la suppression ne concerne pas une seule carte. */
@Composable
fun SheetDeleteIcon() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.errorContainer)
    ) {
        Icon(
            Icons.Default.Delete,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer
        )
    }
}

/** Confirmation avant de supprimer [card], avec ce qui sera perdu. */
@Composable
fun DeleteCardSheet(
    card: LoyaltyCard,
    name: String,
    title: String,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    useCount: Int = 0
) {
    val balance = balanceText(card, LocalResources.current, LocalConfiguration.current.locales[0])
        ?.takeIf { (card.remaining ?: 0) > 0 }
    FidelySheet(
        title = title,
        subtitle = listOf(name, typeLabel(card)).filter { it.isNotEmpty() }.joinToString(" · "),
        leading = { SheetLogo(card) },
        onDismiss = onDismiss
    ) {
        if (balance != null || useCount > 0) {
            SheetPanel {
                balance?.let { LostRow(stringResource(R.string.delete_lost_balance), it) }
                if (useCount > 0) {
                    LostRow(
                        stringResource(R.string.delete_lost_history),
                        pluralStringResource(R.plurals.count_uses, useCount, useCount)
                    )
                }
            }
        }
        SheetText(
            stringResource(
                when {
                    card.hasTickets -> card.type.ticketWords.deleteMessage
                    card.isTemporary -> R.string.delete_message_temporary
                    else -> R.string.delete_message
                }
            )
        )
        SheetActions(
            confirm = stringResource(R.string.delete),
            onConfirm = onDelete,
            onCancel = onDismiss,
            destructive = true
        )
    }
}

@Composable
private fun LostRow(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Box(Modifier.weight(1f)) { SheetText(label) }
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}
