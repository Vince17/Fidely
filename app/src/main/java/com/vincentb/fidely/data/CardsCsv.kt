package com.vincentb.fidely.data

import java.text.Normalizer
import java.util.Locale

/** Une ligne du fichier CSV : nom de la carte, numéro (contenu du code-barres), format ZXing facultatif. */
data class CsvCard(val name: String, val code: String, val format: String?)

/**
 * Lecture / écriture du fichier d'export.
 *
 * Format : `Nom;Numéro;Format`, séparateur « ; » (celui qu'Excel attend en français), UTF-8 avec BOM
 * pour qu'Excel affiche bien les accents. À l'import, on accepte aussi « , » et la tabulation,
 * avec ou sans ligne d'en-tête, et une 3e colonne absente (le format est alors deviné).
 */
object CardsCsv {

    private const val SEPARATOR = ';'
    private const val BOM = '\uFEFF'

    /** Mots reconnus comme en-tête de la colonne « numéro », dans toutes les langues de l'application. */
    private val NUMBER_HEADERS = setOf("numero", "number", "nummer", "code", "codigo", "codice", "barcode")

    fun write(cards: List<LoyaltyCard>, headers: List<String>): String = buildString {
        append(BOM)
        appendRow(headers)
        cards.forEach { appendRow(listOf(it.name, it.code, it.format)) }
    }

    private fun StringBuilder.appendRow(cells: List<String>) {
        append(cells.joinToString(SEPARATOR.toString()) { escape(it) })
        append("\r\n")
    }

    private fun escape(value: String): String =
        if (value.any { it == SEPARATOR || it == '"' || it == '\n' || it == '\r' || it == ',' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }

    fun read(text: String): List<CsvCard> {
        val content = text.removePrefix(BOM.toString())
        val firstLine = content.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()
        val separator = listOf(';', '\t', ',').maxBy { sep -> firstLine.count { it == sep } }

        val rows = parse(content, separator).filter { row -> row.any { it.isNotBlank() } }
        val dataRows = if (rows.firstOrNull()?.isHeader() == true) rows.drop(1) else rows

        return dataRows.mapNotNull { row ->
            val name = row.getOrNull(0)?.trim().orEmpty()
            val code = row.getOrNull(1)?.let(::cleanCode).orEmpty()
            if (name.isEmpty() || code.isEmpty()) return@mapNotNull null
            CsvCard(name, code, row.getOrNull(2)?.trim()?.uppercase(Locale.ROOT)?.ifEmpty { null })
        }
    }

    private fun List<String>.isHeader(): Boolean = getOrNull(1)?.let { normalize(it) in NUMBER_HEADERS } == true

    private fun normalize(value: String): String =
        Normalizer.normalize(value.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")

    /** Accepte aussi la forme `="0123"` qu'utilisent certains tableurs pour garder les zéros de tête. */
    private fun cleanCode(raw: String): String {
        val v = raw.trim()
        return if (v.startsWith("=\"") && v.endsWith("\"")) v.substring(2, v.length - 1) else v
    }

    /** Analyse CSV (RFC 4180) : guillemets, guillemets doublés, retours à la ligne dans une cellule. */
    private fun parse(text: String, separator: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes && c == '"' && text.getOrNull(i + 1) == '"' -> {
                    cell.append('"')
                    i++
                }

                c == '"' && (inQuotes || cell.isEmpty()) -> inQuotes = !inQuotes

                !inQuotes && c == separator -> {
                    row += cell.toString()
                    cell.clear()
                }

                !inQuotes && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                    row += cell.toString()
                    cell.clear()
                    rows += row
                    row = mutableListOf()
                }

                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row += cell.toString()
            rows += row
        }
        return rows
    }
}
