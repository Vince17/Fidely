package com.vincentb.fidely.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CardDao {
    @Query("SELECT * FROM cards ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<LoyaltyCard>>

    @Query("SELECT * FROM cards ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<LoyaltyCard>

    /** Cartes de fidélité seules : les cartes temporaires ont leur propre widget. */
    @Query("SELECT * FROM cards WHERE type IS NULL ORDER BY name COLLATE NOCASE ASC")
    fun observeLoyaltyCards(): Flow<List<LoyaltyCard>>

    @Query("SELECT * FROM cards WHERE type IS NULL ORDER BY name COLLATE NOCASE ASC")
    suspend fun getLoyaltyCards(): List<LoyaltyCard>

    /** Cartes temporaires, archivées comprises : leur numéro d'homonyme en dépend. */
    @Query("SELECT * FROM cards WHERE type IS NOT NULL")
    fun observeTemporaryCards(): Flow<List<LoyaltyCard>>

    @Query("SELECT * FROM cards WHERE type IS NOT NULL")
    suspend fun getTemporaryCards(): List<LoyaltyCard>

    @Query("SELECT * FROM cards WHERE id = :id")
    fun observeById(id: Long): Flow<LoyaltyCard?>

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun getById(id: Long): LoyaltyCard?

    /** Enregistre une consultation de la carte (ouverture de l'écran de détail). */
    @Query("UPDATE cards SET useCount = useCount + 1, lastUsedAt = :now WHERE id = :id")
    suspend fun markUsed(id: Long, now: Long)

    /** Change le nombre de consultations sans toucher à la date de la dernière. */
    @Query("UPDATE cards SET useCount = :count WHERE id = :id")
    suspend fun setUseCount(id: Long, count: Int)

    @Query("UPDATE cards SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Insert
    suspend fun insert(card: LoyaltyCard): Long

    @Update
    suspend fun update(card: LoyaltyCard)

    @Delete
    suspend fun delete(card: LoyaltyCard)

    /** Ajoute des cartes importées et leurs utilisations : toutes, ou aucune en cas d'erreur. Renvoie leurs identifiants. */
    @Transaction
    suspend fun insertAll(cards: List<ImportedCard>, today: Long): List<Long> = cards.map { (card, uses, tickets) ->
        val id = insert(card.withTickets(tickets, today))
        uses.forEach { insertUse(CardUse(cardId = id, amount = it.amount, usedAt = it.usedAt)) }
        insertTickets(tickets.map { it.copy(cardId = id) })
        id
    }

    // ----- Cartes temporaires

    @Query("SELECT * FROM card_uses WHERE cardId = :cardId ORDER BY usedAt DESC, id DESC")
    fun observeUses(cardId: Long): Flow<List<CardUse>>

    @Query("SELECT * FROM card_uses WHERE cardId = :cardId ORDER BY usedAt DESC, id DESC LIMIT 1")
    suspend fun lastUse(cardId: Long): CardUse?

    @Query("SELECT * FROM card_uses ORDER BY id")
    suspend fun getAllUses(): List<CardUse>

    @Insert
    suspend fun insertUse(use: CardUse): Long

    @Delete
    suspend fun deleteUse(use: CardUse)

    @Query("DELETE FROM card_uses WHERE cardId = :cardId")
    suspend fun deleteUses(cardId: Long)

    /** Archive les cartes dont le dernier jour de validité est passé ; renvoie leur nombre. */
    @Query(
        "UPDATE cards SET archivedAt = :now " +
            "WHERE type IS NOT NULL AND archivedAt IS NULL AND keepExpired = 0 AND expiresOn < :today"
    )
    suspend fun archiveExpiredCards(today: Long, now: Long): Int

    /** Un billet expiré laisse d'abord la place aux suivants : la carte n'est archivée qu'avec le dernier. */
    @Transaction
    suspend fun archiveExpired(today: Long, now: Long): Int {
        refreshTicketCards(today)
        return archiveExpiredCards(today, now)
    }

    @Query("UPDATE cards SET archivedAt = :now WHERE id = :id")
    suspend fun archive(id: Long, now: Long)

    /** Décompte [amount] ; la carte est archivée quand il ne reste rien. Renvoie faux si le solde est insuffisant. */
    @Transaction
    suspend fun use(cardId: Long, amount: Long, now: Long): Boolean {
        val card = getById(cardId) ?: return false
        val left = (card.remaining ?: return false) - amount
        if (amount <= 0 || left < 0) return false
        insertUse(CardUse(cardId = cardId, amount = amount, usedAt = now))
        update(card.copy(remaining = left, archivedAt = if (left == 0L) now else card.archivedAt))
        return true
    }

    /** Annule la dernière utilisation et remet la carte parmi les actives. */
    @Transaction
    suspend fun undoLastUse(cardId: Long) {
        val card = getById(cardId) ?: return
        val use = lastUse(cardId) ?: return
        deleteUse(use)
        update(card.copy(remaining = (card.remaining ?: 0) + use.amount, archivedAt = null))
    }

    /**
     * Remet une carte archivée parmi les actives. Une carte épuisée retrouve sa dernière utilisation,
     * sinon elle reviendrait sans rien à utiliser.
     * @return vrai si une utilisation a été annulée
     */
    @Transaction
    suspend fun restore(cardId: Long, today: Long): Boolean {
        val before = getById(cardId) ?: return false
        val lastTicket = getTickets(cardId).filter { it.isUsed }.maxByOrNull { it.usedAt ?: 0 }
        val undone = before.remaining == 0L && (lastTicket != null || lastUse(cardId) != null)
        if (undone) {
            if (lastTicket != null) unuseTicket(lastTicket, today) else undoLastUse(cardId)
        }
        val card = getById(cardId) ?: return false
        update(card.copy(archivedAt = null, keepExpired = card.expiresOn != null && card.expiresOn < today))
        return undone
    }

    /** Enregistre une carte modifiée ; son historique est effacé s'il ne correspond plus à ce qui est décompté. */
    @Transaction
    suspend fun updateEdited(card: LoyaltyCard, clearUses: Boolean) {
        if (clearUses) deleteUses(card.id)
        deleteTickets(card.id)
        update(card)
    }

    // ----- Plusieurs billets sur une carte

    @Query("SELECT * FROM tickets WHERE cardId = :cardId ORDER BY position, id")
    fun observeTickets(cardId: Long): Flow<List<Ticket>>

    @Query("SELECT * FROM tickets WHERE cardId = :cardId ORDER BY position, id")
    suspend fun getTickets(cardId: Long): List<Ticket>

    @Query("SELECT * FROM tickets ORDER BY cardId, position, id")
    suspend fun getAllTickets(): List<Ticket>

    @Query("SELECT * FROM tickets WHERE id = :id")
    suspend fun getTicket(id: Long): Ticket?

    @Insert
    suspend fun insertTickets(tickets: List<Ticket>)

    @Update
    suspend fun updateTicket(ticket: Ticket)

    @Query("DELETE FROM tickets WHERE cardId = :cardId")
    suspend fun deleteTickets(cardId: Long)

    @Query("SELECT * FROM cards WHERE ticketCount > 0 AND archivedAt IS NULL AND expiresOn < :today")
    suspend fun getStaleTicketCards(today: Long): List<LoyaltyCard>

    /** Met à jour les cartes dont le prochain billet vient d'expirer. */
    @Transaction
    suspend fun refreshTicketCards(today: Long) = getStaleTicketCards(today).forEach { card ->
        val updated = card.withTickets(getTickets(card.id), today)
        if (updated != card) update(updated)
    }

    /** Enregistre une carte et ses billets, qui remplacent les précédents. Renvoie l'identifiant de la carte. */
    @Transaction
    suspend fun saveWithTickets(card: LoyaltyCard, tickets: List<Ticket>, today: Long, now: Long): Long {
        val updated = card.archivedByTickets(tickets, today, now).withTickets(tickets, today)
        val id = if (card.id == 0L) insert(updated) else card.id.also { update(updated) }
        deleteUses(id)
        deleteTickets(id)
        insertTickets(tickets.arranged().map { it.copy(cardId = id) })
        return id
    }

    /** Renvoie vrai si c'était le dernier billet : la carte est alors archivée. */
    @Transaction
    suspend fun useTicket(ticketId: Long, today: Long, now: Long): Boolean {
        val ticket = getTicket(ticketId) ?: return false
        updateTicket(ticket.copy(usedAt = now))
        val card = getById(ticket.cardId) ?: return false
        val tickets = getTickets(card.id)
        val updated = card.archivedByTickets(tickets, today, now).withTickets(tickets, today)
        update(updated)
        return updated.isArchived
    }

    /** Remet un billet parmi ceux à utiliser, et sa carte parmi les actives. */
    @Transaction
    suspend fun unuseTicket(ticket: Ticket, today: Long) {
        updateTicket(ticket.copy(usedAt = null))
        val card = getById(ticket.cardId) ?: return
        update(card.copy(archivedAt = null).withTickets(getTickets(card.id), today))
    }

    /** Range [others] dans [card] : leurs billets deviennent les siens, et elles disparaissent. */
    @Transaction
    suspend fun group(card: LoyaltyCard, others: List<LoyaltyCard>, tickets: List<Ticket>, today: Long, now: Long) {
        others.forEach { delete(it) }
        saveWithTickets(card, tickets, today, now)
    }

    /** Annule un regroupement : la carte [before] et les [others] redeviennent ce qu'elles étaient. */
    @Transaction
    suspend fun ungroup(before: LoyaltyCard, others: List<LoyaltyCard>, tickets: List<Ticket>) {
        deleteTickets(before.id)
        update(before)
        others.forEach { insert(it) }
        insertTickets(tickets)
    }
}
