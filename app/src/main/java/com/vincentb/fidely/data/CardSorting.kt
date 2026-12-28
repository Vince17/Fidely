package com.vincentb.fidely.data

import com.vincentb.fidely.settings.CardSort
import java.text.Collator
import java.util.Locale

/** Ordre des cartes, partagé par l'accueil et le widget. */
fun comparatorFor(sort: CardSort): Comparator<LoyaltyCard> {
    // Ordre alphabétique de la langue courante : insensible à la casse et aux accents.
    val collator = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }
    val byName = Comparator<LoyaltyCard> { a, b -> collator.compare(a.name, b.name) }.then(BY_AGE)
    return when (sort) {
        CardSort.ALPHABETICAL -> byName

        CardSort.FREQUENT -> compareByDescending<LoyaltyCard> { it.useCount }.then(byName)

        // Les cartes jamais ouvertes passent après les autres, des plus récemment ajoutées aux plus anciennes.
        CardSort.RECENT -> compareByDescending<LoyaltyCard> { it.lastUsedAt ?: Long.MIN_VALUE }
            .thenByDescending { it.createdAt }
            .then(byName)
    }
}
