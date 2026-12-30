package com.vincentb.fidely.ui

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vincentb.fidely.R
import com.vincentb.fidely.data.BalanceUnit
import com.vincentb.fidely.data.CardUse
import com.vincentb.fidely.data.DEFAULT_CURRENCY
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.data.daysLeft
import com.vincentb.fidely.data.epochDayOf
import com.vincentb.fidely.data.hasBalance
import com.vincentb.fidely.data.hasTickets
import com.vincentb.fidely.data.isArchived
import com.vincentb.fidely.data.parseCents
import com.vincentb.fidely.data.ticketValue
import com.vincentb.fidely.data.ticketsLeft
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

/** En dessous, l'expiration est signalée en couleur. */
private const val URGENT_DAYS = 7L

/** En dessous, on affiche le nombre de jours plutôt que la date. */
private const val SOON_DAYS = 30L

/** Au-delà, les tickets dessinés un par un prendraient trop de place : une barre les remplace. */
private const val MAX_TICKETS = 6

// ----- Textes

/** Symbole de la devise, tel qu'on l'écrit dans cette langue (« € », « CHF », « $US »…). */
fun currencySymbol(code: String, locale: Locale): String = Currency.getInstance(code).getSymbol(locale)

/** Montant dans la devise donnée (null : euro), écrit selon la langue de l'application. */
fun formatAmount(cents: Long, currency: String?, locale: Locale): String = NumberFormat.getCurrencyInstance(locale)
    .also { it.currency = Currency.getInstance(currency ?: DEFAULT_CURRENCY) }
    .format(cents.toBigDecimal().movePointLeft(2))

private fun LoyaltyCard.formatCents(cents: Long, locale: Locale): String = formatAmount(cents, currency, locale)

/** « 32,50 € », « 3 entrées », « 8 trajets »… */
private fun LoyaltyCard.quantity(resources: Resources, locale: Locale, value: Long): String {
    val plural = when {
        type?.unit == BalanceUnit.AMOUNT -> return formatCents(value, locale)
        hasTickets -> R.plurals.count_tickets
        type?.unit == BalanceUnit.ENTRIES -> R.plurals.count_entries
        type?.unit == BalanceUnit.TRIPS -> R.plurals.count_trips
        else -> R.plurals.count_uses
    }
    return resources.getQuantityString(plural, value.toInt(), value.toInt())
}

/** Ce qu'il reste sur la carte, null s'il n'y a pas de solde à suivre. */
fun balanceText(card: LoyaltyCard, resources: Resources, locale: Locale): String? =
    if (card.hasBalance) card.quantity(resources, locale, card.remaining ?: 0) else null

fun formatDay(epochDay: Long, locale: Locale): String =
    LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))

fun expiryText(resources: Resources, locale: Locale, card: LoyaltyCard): String? {
    val day = card.expiresOn ?: return null
    val left = card.daysLeft() ?: return null
    return when {
        left < 0 -> resources.getString(R.string.expired_on, formatDay(day, locale))

        left == 0L -> resources.getString(R.string.expires_today)

        left <= SOON_DAYS -> resources.getQuantityString(R.plurals.expires_in, left.toInt(), left.toInt())

        // Avec plusieurs billets, c'est la date du premier à expirer.
        else -> resources.getString(
            if (card.hasTickets) R.string.expires_from else R.string.expires_on,
            formatDay(day, locale)
        )
    }
}

private val LoyaltyCard.isUrgent: Boolean get() = daysLeft()?.let { it <= URGENT_DAYS } == true

/** Information courte d'une tuile : ce qu'il reste, sinon les jours restants si la fin approche. */
@Composable
fun tileInfo(card: LoyaltyCard): String? {
    val resources = LocalResources.current
    val left = card.daysLeft()
    return when {
        card.hasBalance ->
            card.quantity(resources, LocalConfiguration.current.locales[0], card.remaining ?: 0)

        left != null && left in 0..SOON_DAYS ->
            resources.getQuantityString(R.plurals.days_short, left.toInt(), left.toInt())

        else -> null
    }
}

/** Type affiché : celui saisi librement s'il y en a un, sinon le type choisi. */
@Composable
fun typeLabel(card: LoyaltyCard): String = card.customType ?: card.type?.let { stringResource(it.label) }.orEmpty()

/** Numéro sur une ligne ; trop long, il est coupé au milieu car c'est souvent la fin qui distingue deux billets. */
@Composable
fun CardCode(code: String, style: TextStyle, modifier: Modifier = Modifier) {
    Text(
        code,
        style = style,
        fontFamily = FontFamily.Monospace,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.MiddleEllipsis,
        modifier = modifier
    )
}

// ----- Liste

/** Ligne en forme de ticket : souche à la couleur de l'enseigne, puis nom, type, expiration et solde. */
@Composable
fun TicketCard(
    card: LoyaltyCard,
    name: String,
    brandColor: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    status: String? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    pinned: Boolean = false,
    trailing: @Composable (() -> Unit)? = null
) {
    Column(modifier.fillMaxWidth()) {
        TicketSurface(
            card, name, brandColor, onClick, status, onLongClick, onLongClickLabel, pinned, trailing
        )
        // Tranches des billets suivants, comme une petite pile.
        repeat((card.ticketCount - 1).coerceIn(0, MAX_EDGES)) { TicketEdge(brandColor, it + 1) }
    }
}

/** Au plus deux tranches sous le premier billet, quel que soit leur nombre. */
private const val MAX_EDGES = 2

@Composable
private fun TicketEdge(brandColor: Int?, depth: Int) {
    val inset = 8.dp * depth
    val stub = brandColor?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        Modifier
            .padding(start = inset, end = inset, top = 2.dp)
            .fillMaxWidth()
            .height(7.dp)
            .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        Box(
            Modifier
                .width(STUB_WIDTH - inset)
                .fillMaxHeight()
                .background(stub.copy(alpha = if (depth == 1) 0.8f else 0.55f))
        )
    }
}

@Composable
private fun TicketSurface(
    card: LoyaltyCard,
    name: String,
    brandColor: Int?,
    onClick: () -> Unit,
    status: String?,
    onLongClick: (() -> Unit)?,
    onLongClickLabel: String?,
    pinned: Boolean,
    trailing: @Composable (() -> Unit)?
) {
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    // Surface(onClick) ne gère pas l'appui long : le clic est posé sur le modifier, découpé à la forme du ticket.
    Surface(
        shape = TICKET_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 92.dp)
            .clip(TICKET_SHAPE)
            .combinedClickable(onLongClickLabel = onLongClickLabel, onLongClick = onLongClick, onClick = onClick)
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(STUB_WIDTH)
                    .fillMaxHeight()
                    .background(brandColor?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                LogoImage(
                    card,
                    Modifier
                        .size(68.dp, 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .padding(6.dp)
                )
            }
            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 92.dp)
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (pinned) PinnedMark()
                    Text(
                        name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // Plusieurs billets, plusieurs numéros : ils sont sur la carte ouverte.
                if (!card.hasTickets) CardCode(card.code, MaterialTheme.typography.bodySmall)
                Text(
                    typeLabel(card),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                (status ?: expiryText(resources, locale, card))?.let {
                    val urgent = status == null && card.isUrgent
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (urgent) FontWeight.Medium else null,
                        color = if (urgent) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(end = if (trailing == null) 16.dp else 4.dp)
            ) {
                if (trailing != null) {
                    trailing()
                } else if (card.hasBalance) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            card.quantity(resources, locale, card.remaining ?: 0),
                            style = MaterialTheme.typography.titleMedium
                        )
                        // Carnet de chèques : le solde ne dit pas combien il en reste.
                        if (card.hasTickets && card.ticketValue != null) {
                            val left = card.ticketsLeft
                            Text(
                                resources.getQuantityString(R.plurals.count_vouchers, left, left),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private val STUB_WIDTH = 88.dp
private val TICKET_SHAPE = TicketShape(24.dp, TicketShape.Notches.TopBottom(STUB_WIDTH))

// ----- Détail

/** Bas de l'écran d'une carte temporaire : solde, expiration, action principale et historique. */
@Composable
fun TemporaryPanel(
    card: LoyaltyCard,
    uses: List<CardUse>,
    onUseAmount: () -> Unit,
    onUseOne: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val type = card.type ?: return
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .navigationBarsPadding()
                .padding(24.dp)
        ) {
            if (card.hasBalance) Balance(card)
            ExpiryLine(card)

            val buttonModifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
            when {
                card.isArchived -> {
                    Text(
                        stringResource(R.string.card_archived),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = onRestore, modifier = buttonModifier) {
                        Text(stringResource(R.string.restore))
                    }
                }

                !card.hasBalance -> Button(onClick = onUseOne, modifier = buttonModifier) {
                    Text(stringResource(R.string.mark_used))
                }

                else -> Button(
                    onClick = if (type.unit == BalanceUnit.AMOUNT) onUseAmount else onUseOne,
                    enabled = (card.remaining ?: 0) > 0,
                    modifier = buttonModifier
                ) {
                    Text(
                        stringResource(
                            when (type.unit) {
                                BalanceUnit.AMOUNT -> R.string.use_amount
                                BalanceUnit.ENTRIES -> R.string.use_entry
                                BalanceUnit.TRIPS -> R.string.use_trip
                                BalanceUnit.USES -> R.string.use_one
                            }
                        )
                    )
                }
            }

            if (card.hasBalance && uses.isNotEmpty()) History(card, uses, resources, locale)
        }
    }
}

/** Date d'expiration, en couleur quand elle approche ; rien si la carte n'en a pas. */
@Composable
fun ExpiryLine(card: LoyaltyCard) {
    val locale = LocalConfiguration.current.locales[0]
    val text = expiryText(LocalResources.current, locale, card) ?: return
    val color = if (card.isUrgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painterResource(R.drawable.ic_calendar),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(20.dp)
        )
        // Quand le texte compte les jours, la date exacte est précisée à la suite.
        val exact = card.expiresOn?.takeIf { (card.daysLeft() ?: -1) in 0..SOON_DAYS }
        Text(
            if (exact == null) text else "$text (${formatDay(exact, locale)})",
            style = MaterialTheme.typography.bodyMedium,
            color = color
        )
    }
}

/** Ce qu'il reste sur la carte, en grand, avec un dessin de la part déjà utilisée. */
@Composable
fun Balance(card: LoyaltyCard) {
    val type = card.type ?: return
    val total = card.total ?: return
    val locale = LocalConfiguration.current.locales[0]
    val remaining = card.remaining ?: 0
    val isAmount = type.unit == BalanceUnit.AMOUNT
    Column {
        Text(
            stringResource(
                when (type.unit) {
                    BalanceUnit.AMOUNT -> R.string.remaining_amount
                    BalanceUnit.ENTRIES -> R.string.remaining_entries
                    BalanceUnit.TRIPS -> R.string.remaining_trips
                    BalanceUnit.USES -> R.string.remaining_uses
                }
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (isAmount) card.formatCents(remaining, locale) else remaining.toString(),
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.alignByBaseline()
            )
            Text(
                stringResource(R.string.out_of, if (isAmount) card.formatCents(total, locale) else total.toString()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alignByBaseline()
            )
        }
        Spacer(Modifier.height(8.dp))
        // Le dessin répète le texte au-dessus : inutile de le lire deux fois.
        if (!isAmount && total <= MAX_TICKETS) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.clearAndSetSemantics {}
            ) {
                repeat(total.toInt()) { index ->
                    Icon(
                        painterResource(R.drawable.ic_ticket),
                        contentDescription = null,
                        tint = if (index < remaining) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
        } else {
            LinearProgressIndicator(
                progress = { remaining.toFloat() / total },
                drawStopIndicator = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clearAndSetSemantics {}
            )
        }
    }
}

@Composable
private fun History(card: LoyaltyCard, uses: List<CardUse>, resources: Resources, locale: Locale) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.history),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        uses.forEach { use ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatDay(epochDayOf(use.usedAt), locale), style = MaterialTheme.typography.bodyMedium)
                Text(
                    card.quantity(resources, locale, use.amount),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

/** Saisie du montant dépensé, avec ce qu'il restera sur la carte. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UseAmountSheet(card: LoyaltyCard, name: String, onUse: (Long) -> Unit, onDismiss: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val balance = card.remaining ?: 0
    var input by rememberSaveable { mutableStateOf("") }
    val amount = parseCents(input)
    val tooMuch = amount != null && amount > balance
    val valid = amount != null && !tooMuch
    val focus = remember { FocusRequester() }
    val confirm = { if (amount != null && valid) onUse(amount) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        // À la caisse, le clavier doit s'ouvrir tout de suite.
        LaunchedEffect(Unit) { focus.requestFocus() }
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
        ) {
            Column {
                Text(stringResource(R.string.use_amount), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.use_amount_hint, name, card.formatCents(balance, locale)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(stringResource(R.string.amount_spent)) },
                suffix = { Text(currencySymbol(card.currency ?: DEFAULT_CURRENCY, locale)) },
                singleLine = true,
                isError = tooMuch || (input.isNotBlank() && amount == null),
                supportingText = {
                    Text(
                        when {
                            tooMuch -> stringResource(R.string.amount_too_high)

                            input.isNotBlank() && amount == null -> stringResource(R.string.amount_invalid)

                            amount == balance -> stringResource(R.string.will_be_archived)

                            else -> stringResource(
                                R.string.will_remain,
                                card.formatCents(balance - (amount ?: 0), locale)
                            )
                        }
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { confirm() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { input = balance.toBigDecimal().movePointLeft(2).toPlainString().replace('.', ',') }
                ) { Text(stringResource(R.string.whole_balance)) }
                Button(onClick = confirm, enabled = valid) { Text(stringResource(R.string.save)) }
            }
        }
    }
}
