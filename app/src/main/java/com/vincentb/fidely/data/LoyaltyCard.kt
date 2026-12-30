package com.vincentb.fidely.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Une carte de fidélité, ou une carte / un billet temporaire quand [type] est renseigné.
 *
 * @param code    contenu brut du QR code / code-barres scanné
 * @param format  nom du format ZXing (QR_CODE, EAN_13, CODE_128…) pour pouvoir le redessiner à l'identique
 * @param logoFile nom du fichier du logo dans le dossier interne de l'app (null = pas de logo)
 * @param createdAt date d'ajout dans l'application (ms)
 * @param useCount  nombre de fois où la carte a été ouverte
 * @param lastUsedAt date de la dernière consultation (ms), null si jamais ouverte
 * @param type       type de carte temporaire, null pour une carte de fidélité
 * @param total      montant initial en centimes ou nombre d'utilisations, null si non renseigné
 * @param remaining  ce qu'il reste de [total]
 * @param expiresOn  dernier jour de validité (jours depuis 1970), null si non renseigné
 * @param archivedAt date d'archivage (ms), null si la carte est active
 * @param currency   devise du montant (code ISO), null = euro ou sans montant
 * @param customType type saisi librement quand [type] vaut [TemporaryType.OTHER]
 * @param pinned     carte épinglée en haut de l'accueil (sans effet sur le widget)
 * @param description détails libres d'un billet seul (place, heure…) ; avec plusieurs billets, chacun a les siens
 * @param ticketCount nombre de billets ([Ticket]) réunis, 0 pour une carte à un seul code. [total], [remaining],
 * [expiresOn], [code] et [format] sont alors déduits des billets ([withTickets]). Pour un carnet de chèques, [total]
 * est le montant de tout le carnet ([ticketValue] : celui d'un chèque)
 * @param keepExpired carte expirée puis restaurée à la main : ne plus l'archiver automatiquement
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
    val type: TemporaryType? = null,
    val total: Long? = null,
    val remaining: Long? = null,
    val expiresOn: Long? = null,
    val archivedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val keepExpired: Boolean = false,
    val currency: String? = null,
    val customType: String? = null,
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
    val description: String? = null,
    @ColumnInfo(defaultValue = "0") val ticketCount: Int = 0
)
