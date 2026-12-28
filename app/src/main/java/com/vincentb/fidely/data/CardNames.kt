package com.vincentb.fidely.data

import java.util.Locale

/**
 * Noms affichés des cartes homonymes, par identifiant : « Pathé (1) », « Pathé (2) »… dans l'ordre d'ajout.
 * Une carte dont le nom est unique n'y figure pas.
 *
 * Le numéro n'est pas enregistré : le nom saisi reste intact pour le formulaire, la recherche de logo et l'export.
 * Cartes de fidélité et cartes temporaires sont numérotées à part ; les cartes archivées gardent leur numéro.
 */
fun List<LoyaltyCard>.numberedNames(): Map<Long, String> =
    groupBy { it.isTemporary to it.name.trim().lowercase(Locale.ROOT) }.values
        .filter { it.size > 1 }
        .flatMap { group ->
            group.sortedWith(BY_AGE).mapIndexed { index, card -> card.id to "${card.name.trim()} (${index + 1})" }
        }
        .toMap()

/** De la plus ancienne à la plus récente : ordre des numéros, et départage des homonymes dans les tris. */
val BY_AGE: Comparator<LoyaltyCard> = compareBy({ it.createdAt }, { it.id })
