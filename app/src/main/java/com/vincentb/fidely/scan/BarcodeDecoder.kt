package com.vincentb.fidely.scan

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer

/** Image en niveaux de gris (un octet par pixel, sans remplissage en fin de ligne). */
class GrayImage(val pixels: ByteArray, val width: Int, val height: Int) {

    /** Tourne l'image dans le sens des aiguilles d'une montre ([degrees] : multiple de 90). */
    fun rotated(degrees: Int): GrayImage {
        val out = ByteArray(pixels.size)
        val turn = (degrees % 360 + 360) % 360
        if (turn == 0) return this
        val outWidth = if (turn == 180) width else height
        for (y in 0 until height) {
            for (x in 0 until width) {
                val target = when (turn) {
                    90 -> x * outWidth + (height - 1 - y)
                    180 -> (height - 1 - y) * outWidth + (width - 1 - x)
                    else -> (width - 1 - x) * outWidth + y
                }
                out[target] = pixels[y * width + x]
            }
        }
        return GrayImage(out, outWidth, if (turn == 180) height else width)
    }

    /** Image deux fois plus petite ; la moyenne de 4 pixels lisse le bruit de la caméra. */
    fun halved(): GrayImage {
        val outWidth = width / 2
        val outHeight = height / 2
        val out = ByteArray(outWidth * outHeight)
        for (y in 0 until outHeight) {
            for (x in 0 until outWidth) {
                val i = 2 * y * width + 2 * x
                val sum = gray(i) + gray(i + 1) + gray(i + width) + gray(i + width + 1)
                out[y * outWidth + x] = (sum / 4).toByte()
            }
        }
        return GrayImage(out, outWidth, outHeight)
    }

    private fun gray(index: Int) = pixels[index].toInt() and 0xFF
}

/** Code lu : contenu brut et nom du format ZXing (utilisé pour redessiner le code). */
data class DecodedCode(val text: String, val format: String)

/**
 * Lit les codes d'un flux d'images avec ZXing. À utiliser depuis un seul thread.
 *
 * Chaque image est lue en taille réelle (codes-barres denses) puis réduite de moitié (codes 2D, que le bruit gêne).
 * ZXing ne lit les codes-barres que dans le sens des lignes et préfère les codes sombres sur clair :
 * une image sur deux est donc aussi relue tournée de 90°, l'autre en négatif.
 */
class BarcodeDecoder {

    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to FORMATS,
                DecodeHintType.TRY_HARDER to true,
                // Les caractères de début et de fin font partie du code : à garder pour le redessiner à l'identique.
                DecodeHintType.RETURN_CODABAR_START_END to true
            )
        )
    }
    private var tryRotated = true
    private var previous: DecodedCode? = null

    /** Renvoie le code trouvé, ou null. Un code-barres 1D n'est accepté qu'après deux lectures identiques. */
    fun decode(image: GrayImage): DecodedCode? {
        val small = image.halved()
        val found = read(image.toSource())
            ?: read(small.toSource())
            ?: if (tryRotated) read(image.rotated(90).toSource()) else read(small.toSource().invert())
        tryRotated = !tryRotated
        if (found == null) return null
        // Les formats 1D ont peu ou pas de contrôle d'erreur : une seule lecture peut être fausse.
        val confirmed = found.format in MATRIX_FORMATS || found == previous
        previous = found
        return found.takeIf { confirmed }
    }

    private fun read(source: LuminanceSource): DecodedCode? = runCatching {
        val result = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
        DecodedCode(result.text, result.barcodeFormat.name).takeIf { it.text.isNotEmpty() }
    }.getOrNull()

    private fun GrayImage.toSource() = PlanarYUVLuminanceSource(pixels, width, height, 0, 0, width, height, false)

    private companion object {
        /** Formats que l'application sait aussi redessiner. */
        val FORMATS = listOf(
            BarcodeFormat.QR_CODE,
            BarcodeFormat.CODE_128,
            BarcodeFormat.CODE_39,
            BarcodeFormat.CODE_93,
            BarcodeFormat.CODABAR,
            BarcodeFormat.DATA_MATRIX,
            BarcodeFormat.EAN_13,
            BarcodeFormat.EAN_8,
            BarcodeFormat.ITF,
            BarcodeFormat.UPC_A,
            BarcodeFormat.UPC_E,
            BarcodeFormat.PDF_417,
            BarcodeFormat.AZTEC
        )

        /** Codes 2D, protégés par une correction d'erreurs. */
        val MATRIX_FORMATS = setOf("QR_CODE", "DATA_MATRIX", "PDF_417", "AZTEC")
    }
}
