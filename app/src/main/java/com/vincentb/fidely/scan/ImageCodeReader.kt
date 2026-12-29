package com.vincentb.fidely.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/** Au-delà, l'image est réduite : une photo entière serait longue à lire et lourde en mémoire. */
private const val MAX_DIMENSION = 2600

/** Cherche un code dans une image de la galerie. Renvoie null si elle est illisible ou n'en contient pas. */
suspend fun readCodeFromImage(context: Context, uri: Uri): DecodedCode? = withContext(Dispatchers.Default) {
    // Couvre aussi une image retirée entre-temps ou trop grosse pour la mémoire.
    runCatching { loadBitmap(context, uri)?.toGrayImage()?.let { BarcodeDecoder().decodeStill(it) } }.getOrNull()
}

private fun loadBitmap(context: Context, uri: Uri): Bitmap? {
    fun decode(options: BitmapFactory.Options) =
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(bounds)
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_DIMENSION) sample *= 2
    return decode(BitmapFactory.Options().apply { inSampleSize = sample })
}

/**
 * Image en niveaux de gris, posée sur du blanc (transparence) et entourée d'une marge blanche :
 * ZXing ne lit pas un code-barres recadré au plus près.
 */
private fun Bitmap.toGrayImage(): GrayImage {
    val margin = max(width, height) / 10
    val outWidth = width + 2 * margin
    val outHeight = height + 2 * margin
    val out = ByteArray(outWidth * outHeight) { 0xFF.toByte() }
    val row = IntArray(width)
    for (y in 0 until height) {
        getPixels(row, 0, width, 0, y, width, 1)
        val start = (y + margin) * outWidth + margin
        for (x in 0 until width) {
            val pixel = row[x]
            val alpha = pixel ushr 24
            val luminance = ((pixel shr 16 and 0xFF) + 2 * (pixel shr 8 and 0xFF) + (pixel and 0xFF)) / 4
            out[start + x] = ((luminance * alpha + 255 * (255 - alpha)) / 255).toByte()
        }
    }
    return GrayImage(out, outWidth, outHeight)
}
