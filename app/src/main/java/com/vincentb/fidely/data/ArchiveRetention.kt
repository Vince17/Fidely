package com.vincentb.fidely.data

import java.time.LocalDate
import java.time.Period

/** Durées de conservation des cartes archivées proposées dans les paramètres. */
val ARCHIVE_RETENTIONS: List<Period> = listOf(Period.ofDays(30), Period.ofMonths(3), Period.ofMonths(6))

/** Jours avant la suppression définitive (0 ou moins : à supprimer), null si la carte n'est pas archivée. */
fun LoyaltyCard.daysBeforeDeletion(retention: Period, today: LocalDate = LocalDate.now()): Long? = archivedAt?.let {
    LocalDate.ofEpochDay(epochDayOf(it)).plus(retention).toEpochDay() - today.toEpochDay()
}
