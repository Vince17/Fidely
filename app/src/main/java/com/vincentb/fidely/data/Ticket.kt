package com.vincentb.fidely.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate

/**
 * Un billet d'une carte temporaire qui en réunit plusieurs (5 places de cinéma, 2 concerts d'un festival…).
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

/** Vrai si la carte peut réunir plusieurs billets : ni montant, ni plusieurs entrées sur un même code. */
val LoyaltyCard.isGroupable: Boolean
    get() = type != null && type.unit != BalanceUnit.AMOUNT && (hasTickets || !hasBalance)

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
    return copy(
        code = next.first().code,
        format = next.first().format,
        ticketCount = tickets.size,
        total = tickets.size.toLong(),
        remaining = valid.ifEmpty { unused }.size.toLong(),
        expiresOn = if (valid.isNotEmpty()) valid.mapNotNull { it.expiresOn }.minOrNull() else next.lastExpiry(),
        description = null,
        currency = null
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
