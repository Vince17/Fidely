package com.vincentb.fidely.logo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.LruCache
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Couleur majoritaire d'un logo, pour colorer le fond de l'écran d'une carte. */
object LogoColors {

    /** Le calcul ne dépend que du fichier (nommé de façon unique) : on le garde en mémoire. */
    private val cache = LruCache<String, Int>(64)
    private const val NONE = 0

    /**
     * Renvoie la couleur la plus présente du logo, en ignorant la transparence et les fonds
     * quasi blancs ou quasi noirs (qui ne disent rien de la marque). null si rien d'exploitable.
     */
    suspend fun dominant(context: Context, logoFile: String): Int? {
        cache.get(logoFile)?.let { return it.takeIf { c -> c != NONE } }

        val color = withContext(Dispatchers.Default) {
            LogoStore.loadThumbnail(context, logoFile, 128)?.let(::dominantOf)
        }
        cache.put(logoFile, color ?: NONE)
        return color
    }

    /** Variante synchrone, pour une image déjà chargée (ex. miniature du widget). */
    fun dominant(logoFile: String, bitmap: Bitmap): Int? {
        cache.get(logoFile)?.let { return it.takeIf { c -> c != NONE } }
        val color = dominantOf(bitmap)
        cache.put(logoFile, color ?: NONE)
        return color
    }

    private fun dominantOf(bitmap: Bitmap): Int? {
        val palette = Palette.from(bitmap)
            .clearFilters()
            .addFilter { _, hsl -> hsl[2] in 0.08f..0.93f }
            .generate()
        return palette.dominantSwatch
            // Un swatch minuscule (quelques pixels d'anticrénelage) ne représente pas le logo.
            ?.takeIf { swatch -> swatch.population >= palette.swatches.sumOf { it.population } / 10 }
            ?.rgb
            ?.let { it or 0xFF000000.toInt() }
    }

    /** Vrai si un texte noir est plus lisible qu'un texte blanc sur cette couleur. */
    fun isLight(color: Int): Boolean {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        return 0.299 * r + 0.587 * g + 0.114 * b > 0.6
    }
}
