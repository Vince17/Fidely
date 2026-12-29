package com.vincentb.fidely.data

import androidx.annotation.StringRes
import com.vincentb.fidely.R
import java.time.LocalDate

/** Ce que l'on décompte sur une carte temporaire. */
enum class BalanceUnit { AMOUNT, ENTRIES, TRIPS, USES }

/** Type d'une carte temporaire. Les noms sont enregistrés en base et dans l'export CSV : ne pas les changer. */
enum class TemporaryType(@StringRes val label: Int, val unit: BalanceUnit) {
    GIFT(R.string.type_gift, BalanceUnit.AMOUNT),
    CINEMA(R.string.type_cinema, BalanceUnit.ENTRIES),
    FESTIVAL(R.string.type_festival, BalanceUnit.ENTRIES),
    MUSEUM(R.string.type_museum, BalanceUnit.ENTRIES),
    TRANSPORT(R.string.type_transport, BalanceUnit.TRIPS),
    OTHER(R.string.type_other, BalanceUnit.USES)
}

/**
 * Ce qui est propre à une carte temporaire, tel que saisi dans le formulaire.
 *
 * @param total     montant en centimes ou nombre d'utilisations, null si non renseigné
 * @param expiresOn dernier jour de validité ([LocalDate.toEpochDay]), null si non renseigné
 * @param currency  devise du montant (code ISO), null si l'on ne décompte pas un montant
 * @param customType type saisi librement pour [TemporaryType.OTHER], null si non renseigné
 * @param description détails d'un billet seul, null si non renseignés
 */
data class TemporaryDetails(
    val type: TemporaryType,
    val total: Long?,
    val expiresOn: Long?,
    val currency: String?,
    val customType: String?,
    val description: String?
)

/** Raison pour laquelle une carte est archivée. */
enum class ArchiveReason { USED, EXPIRED, MANUAL }

val LoyaltyCard.isTemporary: Boolean get() = type != null

val LoyaltyCard.isArchived: Boolean get() = archivedAt != null

/** Vrai s'il y a un solde à suivre ; un billet d'une seule entrée (ou sans nombre) n'en a pas. */
val LoyaltyCard.hasBalance: Boolean
    get() = type != null && total != null && (type.unit == BalanceUnit.AMOUNT || total > 1)

/** Jours avant l'expiration (0 = dernier jour, négatif = expirée), null sans date. */
fun LoyaltyCard.daysLeft(today: LocalDate = LocalDate.now()): Long? = expiresOn?.let { it - today.toEpochDay() }

fun LoyaltyCard.archiveReason(): ArchiveReason {
    val archivedOn = archivedAt?.let { epochDayOf(it) }
    return when {
        remaining == 0L -> ArchiveReason.USED
        expiresOn != null && archivedOn != null && expiresOn < archivedOn -> ArchiveReason.EXPIRED
        hasBalance -> ArchiveReason.MANUAL
        else -> ArchiveReason.USED
    }
}

/** Les plus proches de l'expiration d'abord, celles sans date à la fin. */
val BY_EXPIRY: Comparator<LoyaltyCard> = compareBy<LoyaltyCard, Long?>(nullsLast()) { it.expiresOn }
    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    .then(BY_AGE)
