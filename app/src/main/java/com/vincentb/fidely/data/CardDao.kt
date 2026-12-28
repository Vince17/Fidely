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
    suspend fun insertAll(cards: List<Pair<LoyaltyCard, List<CsvUse>>>): List<Long> = cards.map { (card, uses) ->
        val id = insert(card)
        uses.forEach { insertUse(CardUse(cardId = id, amount = it.amount, usedAt = it.usedAt)) }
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
    suspend fun archiveExpired(today: Long, now: Long): Int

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
        val undone = getById(cardId)?.remaining == 0L && lastUse(cardId) != null
        if (undone) undoLastUse(cardId)
        val card = getById(cardId) ?: return false
        update(card.copy(archivedAt = null, keepExpired = card.expiresOn != null && card.expiresOn < today))
        return undone
    }

    /** Enregistre une carte modifiée ; son historique est effacé s'il ne correspond plus à ce qui est décompté. */
    @Transaction
    suspend fun updateEdited(card: LoyaltyCard, clearUses: Boolean) {
        if (clearUses) deleteUses(card.id)
        update(card)
    }
}
