package com.vincentb.fidely.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vincentb.fidely.R
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.data.Ticket
import com.vincentb.fidely.data.isArchived
import com.vincentb.fidely.data.isExpired
import com.vincentb.fidely.data.isUsed
import com.vincentb.fidely.data.ticketValue
import com.vincentb.fidely.data.ticketsLeft
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Au-delà, les points de repère sous le code ne tiendraient plus sur une ligne. */
private const val MAX_DOTS = 12

/** Derniers caractères du numéro, pour reconnaître un billet dans la liste. */
private const val CODE_TAIL = 4

/** Description d'un billet à afficher : son titre et le groupe éventuel, puis le texte. */
data class TicketDescription(val title: String, val group: String?, val text: String, val ticketId: Long?)

/** « 15 janv. 2027 » : la liste des billets n'a pas la place d'une date en toutes lettres. */
private fun formatShortDay(epochDay: Long, locale: Locale): String =
    LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))

/** Haut de l'écran d'une carte à plusieurs billets : un seul code à la fois, pour que la caisse lise le bon. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TicketsContent(
    card: LoyaltyCard,
    name: String,
    tickets: List<Ticket>,
    selected: Ticket,
    background: Color,
    onSelect: (Ticket) -> Unit,
    onShowDescription: (Ticket) -> Unit,
    onBarcodeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val index = tickets.indexOfFirst { it.id == selected.id }
    val words = card.type.ticketWords
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.padding(bottom = 16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            Surface(shape = RoundedCornerShape(14.dp), color = Color.White, shadowElevation = 2.dp) {
                LogoImage(
                    card,
                    Modifier
                        .size(84.dp, 52.dp)
                        .padding(6.dp)
                )
            }
            Column(Modifier.weight(1f, fill = false)) {
                Text(
                    name,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(typeLabel(card), style = MaterialTheme.typography.bodySmall)
            }
        }

        val groups = tickets.map { it.groupName }.distinct()
        if (groups.size > 1) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 16.dp)
            ) {
                groups.forEach { group ->
                    GroupChip(
                        text = group ?: stringResource(words.groupNone),
                        selected = group == selected.groupName,
                        background = background,
                        onClick = {
                            val members = tickets.filter { it.groupName == group }
                            onSelect(members.firstOrNull { !it.isUsed } ?: members.first())
                        }
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
            // Même largeur que le bouton : le nom reste centré.
            if (selected.description != null) Spacer(Modifier.width(48.dp))
            Text(
                if (selected.label == null) {
                    stringResource(words.position, "${index + 1}", "${tickets.size}")
                } else {
                    stringResource(R.string.ticket_position_named, selected.label, "${index + 1}", "${tickets.size}")
                },
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (selected.description != null) {
                DescriptionButton(ticketName(selected, words)) { onShowDescription(selected) }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onSelect(tickets[index - 1]) }, enabled = index > 0) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(words.previous),
                    modifier = Modifier.size(32.dp)
                )
            }
            BarcodePanel(
                card = card.copy(code = selected.code, format = selected.format),
                compact = true,
                onClick = onBarcodeClick,
                // Billet déjà utilisé : code estompé, pour ne pas le présenter par erreur.
                modifier = Modifier
                    .weight(1f)
                    .alpha(if (selected.isUsed) 0.35f else 1f)
            )
            IconButton(onClick = { onSelect(tickets[index + 1]) }, enabled = index < tickets.lastIndex) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(words.next),
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        CardNumber(selected.code)
        if (tickets.size <= MAX_DOTS) Dots(tickets, index)
    }
}

@Composable
private fun GroupChip(text: String, selected: Boolean, background: Color, onClick: () -> Unit) {
    val content = LocalContentColor.current
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) content else Color.Transparent,
        contentColor = if (selected) background else content,
        border = BorderStroke(1.dp, content)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}

/** Un point par billet : allongé pour celui qui est affiché, estompé pour ceux qui sont utilisés. */
@Composable
private fun Dots(tickets: List<Ticket>, index: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tickets.forEachIndexed { i, ticket ->
            val alpha = when {
                i == index -> 1f
                ticket.isUsed -> 0.25f
                else -> 0.6f
            }
            Box(
                Modifier
                    .size(width = if (i == index) 20.dp else 8.dp, height = 8.dp)
                    .clip(CircleShape)
                    .background(LocalContentColor.current.copy(alpha = alpha))
            )
        }
    }
}

@Composable
fun DescriptionButton(name: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = stringResource(R.string.description_of, name),
            modifier = Modifier.size(20.dp)
        )
    }
}

/** Bas de l'écran d'une carte à plusieurs billets : ce qu'il reste, l'action, puis tous les billets. */
@Composable
fun TicketsPanel(
    card: LoyaltyCard,
    tickets: List<Ticket>,
    selected: Ticket,
    onSelect: (Ticket) -> Unit,
    onUse: () -> Unit,
    onUnuse: () -> Unit,
    onRestore: () -> Unit,
    onShowDescription: (Ticket) -> Unit,
    modifier: Modifier = Modifier
) {
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val words = card.type.ticketWords
    val left = card.ticketsLeft
    val leftText = resources.getQuantityString(words.left, left, left)
    val value = card.ticketValue
    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            val headerModifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)
            if (value != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = headerModifier) {
                    Balance(card)
                    Text(
                        leftText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ExpiryLine(card)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = headerModifier) {
                    Text(
                        leftText,
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.alignByBaseline()
                    )
                    Text(
                        stringResource(R.string.out_of, tickets.size.toString()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.alignByBaseline()
                    )
                }
            }

            val buttonModifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
            when {
                card.isArchived -> OutlinedButton(onClick = onRestore, modifier = buttonModifier) {
                    Text(stringResource(R.string.restore))
                }

                selected.isUsed -> OutlinedButton(onClick = onUnuse, modifier = buttonModifier) {
                    Text(stringResource(R.string.ticket_unuse))
                }

                else -> Button(onClick = onUse, modifier = buttonModifier) {
                    Text(
                        stringResource(R.string.mark_ticket_used, ticketName(selected, words)),
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            // Une seule date pour tout le carnet : elle est déjà au-dessus, chaque ligne montre plutôt le montant.
            val amount = value?.takeIf { tickets.distinctBy { it.expiresOn }.size == 1 }
                ?.let { formatAmount(it, card.currency, locale) }
            val grouped = tickets.any { it.groupName != null }
            tickets.forEachIndexed { index, ticket ->
                if (grouped && (index == 0 || tickets[index - 1].groupName != ticket.groupName)) {
                    Text(
                        ticket.groupName ?: stringResource(words.groupNone),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)
                            .semantics { heading() }
                    )
                }
                TicketRow(
                    ticket = ticket,
                    name = ticketName(ticket, words),
                    amount = amount,
                    selected = ticket.id == selected.id,
                    onClick = { onSelect(ticket) },
                    onShowDescription = { onShowDescription(ticket) }
                )
            }
        }
    }
}

/** @param amount montant affiché à la place de la date d'expiration, null pour garder la date */
@Composable
private fun TicketRow(
    ticket: Ticket,
    name: String,
    amount: String?,
    selected: Boolean,
    onClick: () -> Unit,
    onShowDescription: () -> Unit
) {
    val expired = !ticket.isUsed && ticket.isExpired()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(start = 8.dp)
    ) {
        if (ticket.isUsed) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        } else {
            Icon(
                painterResource(R.drawable.ic_ticket),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        // Nom et numéro prennent la place libre : la date reste calée à droite.
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Text(
                name,
                style = MaterialTheme.typography.titleSmall,
                textDecoration = if (ticket.isUsed) TextDecoration.LineThrough else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(start = 10.dp)
            )
            Text(
                "… ${ticket.code.takeLast(CODE_TAIL)}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
        val locale = LocalConfiguration.current.locales[0]
        val status = when {
            ticket.isUsed -> stringResource(R.string.ticket_status_used)
            expired -> stringResource(R.string.ticket_status_expired)
            else -> amount ?: ticket.expiresOn?.let { formatShortDay(it, locale) }.orEmpty()
        }
        Text(
            status,
            style = MaterialTheme.typography.bodySmall,
            color = if (expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(end = if (ticket.description == null) 12.dp else 0.dp)
        )
        if (ticket.description != null) DescriptionButton(name, onShowDescription)
    }
}

/** Détails libres d'un billet, tels qu'ils ont été saisis. */
@Composable
fun TicketDescriptionDialog(description: TicketDescription, onEdit: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Info, contentDescription = null) },
        title = { Text(description.title, textAlign = TextAlign.Center) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                description.group?.let {
                    Text(it, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
                Text(
                    description.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        dismissButton = { TextButton(onClick = onEdit) { Text(stringResource(R.string.edit)) } }
    )
}
