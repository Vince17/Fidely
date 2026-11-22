package com.vincentb.fidely.barcode

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter

/** Redessine un QR code ou code-barres à partir de son contenu et de son format. */
object BarcodeRenderer {

    fun render(code: String, formatName: String, size: Int = 1024): Bitmap? {
        val format = runCatching { BarcodeFormat.valueOf(formatName) }.getOrDefault(BarcodeFormat.QR_CODE)
        return encode(code, format, size)
            // Si le format d'origine ne sait pas encoder ce contenu, on se rabat sur un QR code.
            ?: if (format != BarcodeFormat.QR_CODE) encode(code, BarcodeFormat.QR_CODE, size) else null
    }

    /**
     * Dessine le code dans le format demandé, sans repli sur un QR code.
     * Renvoie null si ce contenu ne peut pas être encodé dans ce format (sert à valider une saisie manuelle).
     */
    fun renderExact(code: String, formatName: String, size: Int = 1024): Bitmap? {
        val format = runCatching { BarcodeFormat.valueOf(formatName) }.getOrNull() ?: return null
        if (code.isEmpty()) return null
        return encode(code, format, size)
    }

    /**
     * Devine le format le plus probable pour un numéro saisi à la main :
     * EAN-13 / EAN-8 / UPC-A pour les numéros de la bonne longueur (avec clé de contrôle valide),
     * Code 128 sinon (le format le plus courant sur les cartes de fidélité), QR code en dernier recours.
     */
    fun guessFormat(code: String): String {
        if (code.all { it.isDigit() }) {
            val candidate = when (code.length) {
                13 -> "EAN_13"
                8 -> "EAN_8"
                12 -> "UPC_A"
                else -> null
            }
            if (candidate != null && hasValidCheckDigit(code)) return candidate
        }
        return if (code.all { it.code in 32..126 }) "CODE_128" else "QR_CODE"
    }

    /** Clé de contrôle GTIN (EAN-8, UPC-A, EAN-13). */
    private fun hasValidCheckDigit(code: String): Boolean {
        val digits = code.map { it - '0' }
        val body = digits.dropLast(1).reversed()
        val sum = body.withIndex().sumOf { (i, d) -> if (i % 2 == 0) d * 3 else d }
        return (10 - sum % 10) % 10 == digits.last()
    }

    private fun encode(code: String, format: BarcodeFormat, size: Int): Bitmap? = runCatching {
        val isSquare = format == BarcodeFormat.QR_CODE ||
            format == BarcodeFormat.DATA_MATRIX ||
            format == BarcodeFormat.AZTEC
        val width = size
        val height = if (isSquare) size else size / 3

        val hints = HashMap<EncodeHintType, Any>()
        hints[EncodeHintType.MARGIN] = 1
        if (format == BarcodeFormat.QR_CODE) hints[EncodeHintType.CHARACTER_SET] = "UTF-8"

        val matrix = MultiFormatWriter().encode(code, format, width, height, hints)
        val pixels = IntArray(matrix.width * matrix.height)
        for (y in 0 until matrix.height) {
            val offset = y * matrix.width
            for (x in 0 until matrix.width) {
                pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    }.getOrNull()
}
