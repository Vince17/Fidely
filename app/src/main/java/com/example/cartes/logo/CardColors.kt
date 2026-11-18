package com.example.cartes.logo

/**
 * Couleur « de marque » d'une carte, commune à l'accueil, à l'écran de la carte et au widget :
 * la couleur majoritaire du logo, sinon une couleur choisie de façon stable à partir du nom
 * (une carte sans logo garde toujours la même couleur).
 */
object CardColors {

    private val FALLBACK = intArrayOf(
        0xFF1E3A8A.toInt(), // bleu
        0xFF15803D.toInt(), // vert
        0xFFC2410C.toInt(), // orange
        0xFFB91C1C.toInt(), // rouge
        0xFFBE185D.toInt(), // rose
        0xFF6D28D9.toInt(), // violet
        0xFF0E7490.toInt(), // bleu canard
        0xFF4D7C0F.toInt(), // olive
    )

    fun fallback(name: String): Int =
        FALLBACK[Math.floorMod(name.trim().lowercase().hashCode(), FALLBACK.size)]

    /** Texte / icônes lisibles sur cette couleur. */
    fun onColor(color: Int): Int =
        if (LogoColors.isLight(color)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
}
