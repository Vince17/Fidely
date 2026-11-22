package com.vincentb.fidely.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Une carte de fidélité.
 *
 * @param code    contenu brut du QR code / code-barres scanné
 * @param format  nom du format ZXing (QR_CODE, EAN_13, CODE_128…) pour pouvoir le redessiner à l'identique
 * @param logoFile nom du fichier du logo dans le dossier interne de l'app (null = pas de logo)
 * @param createdAt date d'ajout dans l'application (ms)
 * @param useCount  nombre de fois où la carte a été ouverte
 * @param lastUsedAt date de la dernière consultation (ms), null si jamais ouverte
 */
@Entity(tableName = "cards")
data class LoyaltyCard(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val code: String,
    val format: String = "QR_CODE",
    val logoFile: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val useCount: Int = 0,
    val lastUsedAt: Long? = null,
)
