package com.vincentb.fidely.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Une utilisation (même partielle) d'une carte temporaire.
 *
 * @param amount montant dépensé en centimes, ou nombre d'entrées / de trajets
 * @param usedAt date de l'utilisation (ms)
 */
@Entity(
    tableName = "card_uses",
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
data class CardUse(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardId: Long,
    val amount: Long,
    val usedAt: Long
)
