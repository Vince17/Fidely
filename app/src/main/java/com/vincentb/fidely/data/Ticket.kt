package com.vincentb.fidely.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate

/**
 * Un billet d'une carte temporaire qui en réunit plusieurs (5 places de cinéma, 2 concerts d'un festival, 11 chèques
 * cadeaux de 10 €…).
 * Une carte d'un seul billet n'a pas de ligne ici : son code et sa date sont sur la carte.
 *
 * @param position    rang dans la carte, dont est tiré le nom par défaut (« Billet 2 »)
 * @param label       nom saisi, null pour le nom par défaut
 * @param groupName   groupe facultatif (concert, séance, jour), null si le billet n'en a pas
 * @param description détails libres sur plusieurs lignes (place, heure, porte…), null si non renseignés
 * @param expiresOn   dernier jour de validité (jours depuis 1970), null si non renseigné
 * @param usedAt      date d'utilisation (ms), null si le billet est encore à utiliser
 */
@Entity(
    tableName = "tickets",
    foreignKeys = [
        ForeignKey(
            entity = LoyaltyCard::class,
            parentColumns = ["id"],
            childColumns = ["cardId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("cardId")]
)
data class Ticket(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardId: Long = 0,
    val position: Int = 0,
    val code: String,
    val format: String,
    val label: String? = null,
    val groupName: String? = null,
    val description: String? = null,
    val expiresOn: Long? = null,
    val usedAt: Long? = null
)

val Ticket.isUsed: Boolean get() = usedAt != null

fun Ticket.isExpired(today: Long = LocalDate.now().toEpochDay()): Boolean = expiresOn != null && expiresOn < today

/** Vrai si la carte réunit plusieurs billets. */
val LoyaltyCard.hasTickets: Boolean get() = ticketCount > 0

/** Montant (centimes) d'un chèque, le même pour tout le carnet ; null si la carte ne décompte pas un montant. */
val LoyaltyCard.ticketValue: Long?
    get() = total?.takeIf { type?.unit == BalanceUnit.AMOUNT }?.div(ticketCount.coerceAtLeast(1))

/** Nombre de billets ou de chèques encore à utiliser. */
val LoyaltyCard.ticketsLeft: Int get() = ((remaining ?: 0) / (ticketValue?.takeIf { it > 0 } ?: 1)).toInt()

/**
 * Vrai si la carte peut réunir plusieurs billets : ni plusieurs entrées sur un même code, ni montant déjà entamé (un
 * chèque s'utilise en une fois).
 */
val LoyaltyCard.isGroupable: Boolean
    get() = when {
        type == null -> false
        type.unit == BalanceUnit.AMOUNT -> ticketValue != null && (hasTickets || remaining == total)
        else -> hasTickets || !hasBalance
    }

/** Un carnet ne mélange ni les montants ni les devises, et un chèque ne rejoint pas des billets. */
fun LoyaltyCard.canGroupWith(other: LoyaltyCard): Boolean = isGroupable && other.isGroupable &&
    ticketValue == other.ticketValue && (currency ?: DEFAULT_CURRENCY) == (other.currency ?: DEFAULT_CURRENCY)

/** Billets d'un même groupe côte à côte, dans l'ordre où les groupes apparaissent, et rangs à jour. */
fun List<Ticket>.arranged(): List<Ticket> = groupBy { it.groupName }.values.flatten()
    .mapIndexed { index, ticket -> ticket.copy(position = index) }

/** Le code porté par la carte elle-même, sous forme de billet. */
fun LoyaltyCard.toTicket(): Ticket = Ticket(
    cardId = id,
    code = code,
    format = format,
    description = description,
    expiresOn = expiresOn,
    usedAt = archivedAt?.takeIf { archiveReason() == ArchiveReason.USED }
)

/**
 * Reporte sur la carte ce que l'accueil, les tris et le widget lisent sans charger les billets : leur nombre, ceux qui
 * restent, la prochaine expiration et le code du prochain billet. Un billet expiré ne compte plus tant qu'il en reste
 * un valable. Dépend du jour : à refaire quand un billet expire.
 */
fun LoyaltyCard.withTickets(tickets: List<Ticket>, today: Long): LoyaltyCard {
    if (tickets.isEmpty()) return this
    val unused = tickets.filterNot { it.isUsed }
    val valid = unused.filterNot { it.isExpired(today) }
    val next = valid.ifEmpty { unused }.ifEmpty { tickets }
    val isAmount = type?.unit == BalanceUnit.AMOUNT
    val value = if (isAmount) ticketValue else 1L
    return copy(
        code = next.first().code,
        format = next.first().format,
        ticketCount = tickets.size,
        total = value?.times(tickets.size),
        remaining = value?.times(valid.ifEmpty { unused }.size),
        expiresOn = if (valid.isNotEmpty()) valid.mapNotNull { it.expiresOn }.minOrNull() else next.lastExpiry(),
        description = null,
        currency = currency.takeIf { isAmount }
    )
}

private fun List<Ticket>.lastExpiry(): Long? = mapNotNull { it.expiresOn }.maxOrNull()

/** Archive la carte s'il n'y a plus rien à utiliser ; la réactive si un billet valable y revient. */
fun LoyaltyCard.archivedByTickets(tickets: List<Ticket>, today: Long, now: Long): LoyaltyCard {
    val unused = tickets.filterNot { it.isUsed }
    val usable = unused.any { keepExpired || !it.isExpired(today) }
    return when {
        !usable -> copy(archivedAt = archivedAt ?: now)
        archivedAt != null && archiveReason() != ArchiveReason.MANUAL -> copy(archivedAt = null)
        else -> this
    }
}
