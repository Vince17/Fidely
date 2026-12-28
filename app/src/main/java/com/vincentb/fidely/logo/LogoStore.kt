package com.vincentb.fidely.logo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Télécharge, redimensionne et range les logos dans le stockage interne de l'app,
 * pour qu'ils restent disponibles hors-ligne (et pour le widget).
 */
class LogoStore(private val context: Context, private val http: OkHttpClient) {
    /** Télécharge une image depuis une URL. Renvoie le nom du fichier enregistré, ou null en cas d'échec. */
    suspend fun saveFromUrl(url: String): String? = withContext(Dispatchers.IO) {
        val bytes = download(url)
        bytes?.let { decodeScaled(it, STORED_MAX_DIMENSION) }?.let { saveBitmap(it) }
    }

    /** Copie une image choisie dans la galerie. */
    suspend fun saveFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
            ?.let { decodeScaled(it, STORED_MAX_DIMENSION) }
            ?.let { saveBitmap(it) }
    }

    /** Range une image déjà lue (import). À appeler hors du thread principal. */
    fun saveBytes(bytes: ByteArray): String? =
        runCatching { decodeScaled(bytes, STORED_MAX_DIMENSION) }.getOrNull()?.let { saveBitmap(it) }

    suspend fun delete(fileName: String) = withContext(Dispatchers.IO) {
        file(context, fileName).delete()
    }

    private fun download(url: String): ByteArray? = runCatching {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.isSuccessful) response.body?.bytes() else null
        }
    }.getOrNull()

    private fun saveBitmap(bitmap: Bitmap): String? = runCatching {
        val name = "${UUID.randomUUID()}.png"
        file(context, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        name
    }.getOrNull()

    companion object {
        private const val STORED_MAX_DIMENSION = 512

        private fun dir(context: Context): File = File(context.filesDir, "logos").apply { mkdirs() }

        fun file(context: Context, fileName: String): File = File(dir(context), fileName)

        /** Version réduite d'un logo (pour le widget, dont la taille mémoire est limitée). */
        fun loadThumbnail(context: Context, fileName: String, maxDimension: Int): Bitmap? = runCatching {
            val f = file(context, fileName)
            if (f.exists()) decodeScaled(f.readBytes(), maxDimension) else null
        }.getOrNull()

        private fun decodeScaled(bytes: ByteArray, maxDimension: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxDimension &&
                bounds.outHeight / (sample * 2) >= maxDimension
            ) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null

            val scale = maxDimension.toFloat() / max(decoded.width, decoded.height)
            if (scale >= 1f) return decoded
            return decoded.scale(
                (decoded.width * scale).roundToInt().coerceAtLeast(1),
                (decoded.height * scale).roundToInt().coerceAtLeast(1)
            )
        }
    }
}
