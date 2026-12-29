package com.vincentb.fidely.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.vincentb.fidely.CardsApp
import com.vincentb.fidely.R
import com.vincentb.fidely.data.AppDatabase
import com.vincentb.fidely.data.BY_EXPIRY
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.data.daysLeft
import com.vincentb.fidely.data.isArchived
import com.vincentb.fidely.data.numberedNames
import com.vincentb.fidely.settings.AppSettings
import com.vincentb.fidely.ui.balanceText
import com.vincentb.fidely.ui.formatDay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

private val TICKET_HEIGHT = 54.dp
private val STUB_WIDTH = 66.dp

private val TICKET_BODY = Color(0xFFFFFBF6)
private val TICKET_TEXT = Color(0xFF1B1646)
private val TICKET_TEXT_SECONDARY = Color(0xFF5B5670)

/** @param details date d'expiration, sinon type de la carte */
private data class WidgetTicket(val tile: WidgetTile, val details: String, val balance: String?)

/** Widget des cartes temporaires : une liste de tickets, ceux qui expirent le plus tôt en premier. */
class TemporaryWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repository = (context.applicationContext as CardsApp).settings
        val dao = AppDatabase.get(context).cardDao()
        val emptyText = context.getString(R.string.widget_temporary_empty)
        val firstCards = withContext(Dispatchers.IO) {
            // Un billet expiré depuis le dernier dessin laisse la place au suivant.
            dao.refreshTicketCards(LocalDate.now().toEpochDay())
            dao.getTemporaryCards()
        }
        val firstTickets = loadTickets(context, firstCards, repository.settings.value)

        // Même principe que LoyaltyWidget : premier affichage déjà prêt, puis réglages et cartes observés.
        provideContent {
            val settings by repository.settings.collectAsState()
            val cardsFlow = remember { dao.observeTemporaryCards() }
            val cards by cardsFlow.collectAsState(initial = firstCards)
            val tickets by produceState(
                initialValue = firstTickets,
                cards,
                settings.widgetMaxCards,
                settings.logoBackground
            ) {
                value = loadTickets(context, cards, settings)
            }
            TicketList(tickets, styleOf(settings), emptyText)
        }
    }
}

private suspend fun loadTickets(context: Context, cards: List<LoyaltyCard>, settings: AppSettings): List<WidgetTicket> =
    withContext(Dispatchers.IO) {
        val resources = context.resources
        val locale = resources.configuration.locales[0]
        val names = cards.numberedNames()
        cards
            // Une carte expirée n'est archivée qu'à l'ouverture de l'application : on la masque dès maintenant.
            .filter { !it.isArchived && (it.keepExpired || (it.daysLeft() ?: 0) >= 0) }
            .sortedWith(BY_EXPIRY)
            .let { if (settings.widgetMaxCards > 0) it.take(settings.widgetMaxCards) else it }
            .map { card ->
                WidgetTicket(
                    tile = widgetTile(context, card, names[card.id] ?: card.name, settings),
                    // Date et non « dans 3 jours » : le widget n'est redessiné qu'une fois par jour.
                    details = card.expiresOn?.let { resources.getString(R.string.expires_on, formatDay(it, locale)) }
                        ?: card.customType
                        ?: card.type?.let { resources.getString(it.label) }.orEmpty(),
                    balance = balanceText(card, resources, locale)
                )
            }
    }

@Composable
private fun TicketList(tickets: List<WidgetTicket>, style: WidgetStyle, emptyText: String) {
    val context = LocalContext.current
    WidgetFrame(style, emptyText.takeIf { tickets.isEmpty() }) {
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            items(tickets, itemId = { it.tile.id }) { ticket -> TicketRow(ticket, context) }
        }
    }
}

/** Même dessin que [com.vincentb.fidely.ui.TicketCard] : souche colorée avec le logo, puis nom, expiration et solde. */
@Composable
private fun TicketRow(ticket: WidgetTicket, context: Context) {
    val tile = ticket.tile
    Box(modifier = GlanceModifier.fillMaxWidth().height(TICKET_HEIGHT + TILE_GAP * 2).padding(TILE_GAP)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ColorProvider(TICKET_BODY))
                .cornerRadius(12.dp)
                .clickable(openCardAction(context, tile.id))
        ) {
            Box(
                modifier = GlanceModifier
                    .width(STUB_WIDTH)
                    .fillMaxHeight()
                    .background(ColorProvider(tile.brandColor?.let { Color(it) } ?: NEUTRAL_CARD))
                    .padding(6.dp)
            ) {
                LogoPatch(tile, small = false, modifier = GlanceModifier.fillMaxSize())
            }
            Column(modifier = GlanceModifier.defaultWeight().padding(horizontal = 10.dp)) {
                Text(
                    text = tile.label,
                    maxLines = 1,
                    style = TextStyle(
                        color = ColorProvider(TICKET_TEXT),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                Text(
                    text = ticket.details,
                    maxLines = 1,
                    style = TextStyle(color = ColorProvider(TICKET_TEXT_SECONDARY), fontSize = 11.sp)
                )
            }
            if (ticket.balance != null) {
                Text(
                    text = ticket.balance,
                    maxLines = 1,
                    style = TextStyle(
                        color = ColorProvider(TICKET_TEXT),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    modifier = GlanceModifier.padding(end = 12.dp)
                )
            }
        }
    }
}
