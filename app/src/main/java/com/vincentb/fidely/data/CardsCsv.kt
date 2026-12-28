package com.vincentb.fidely.data

import java.text.Normalizer
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * Une ligne du fichier CSV : nom de la carte, numéro (contenu du code-barres), format ZXing facultatif,
 * puis les champs des cartes temporaires (mêmes unités que [LoyaltyCard]).
 */
data class CsvCard(
    val name: String,
    val code: String,
    val format: String?,
    val type: TemporaryType? = null,
    val total: Long? = null,
    val remaining: Long? = null,
    val expiresOn: Long? = null,
    val archivedAt: Long? = null,
    val currency: String? = null,
    val customType: String? = null,
    val pinned: Boolean = false
)

/** Montant saisi (« 32,50 », « 32.5 », « 32 ») en centimes ; null s'il est vide, nul ou mal formé. */
fun parseCents(text: String): Long? = text.trim().replace(',', '.')
    .takeIf { it.matches(Regex("\\d{1,7}(\\.\\d{0,2})?")) }
    ?.toBigDecimalOrNull()
    ?.movePointRight(2)
    ?.toLong()
    ?.takeIf { it > 0 }

/**
 * Lecture / écriture du fichier d'export.
 *
 * Format : `Nom;Numéro;Format`, suivi pour les cartes temporaires de
 * `Type;Total;Restant;Expiration;Archivage;Devise;Type personnalisé` (montants à point décimal, dates AAAA-MM-JJ,
 * historique non inclus), puis pour toutes `Épinglée` (1 ou vide).
 * Séparateur « ; » (celui qu'Excel attend en français), UTF-8 avec BOM
 * pour qu'Excel affiche bien les accents. À l'import, on accepte aussi « , » et la tabulation,
 * avec ou sans ligne d'en-tête, et une 3e colonne absente (le format est alors deviné).
 */
object CardsCsv {

    private const val SEPARATOR = ';'
    private const val TEMPORARY_COLUMNS = 7
    private const val PINNED_COLUMN = 3 + TEMPORARY_COLUMNS
    private const val BOM = '\uFEFF'

    /** Mots reconnus comme en-tête de la colonne « numéro », dans toutes les langues de l'application. */
    private val NUMBER_HEADERS = setOf("numero", "number", "nummer", "code", "codigo", "codice", "barcode")

    fun write(cards: List<LoyaltyCard>, headers: List<String>): String = buildString {
        append(BOM)
        appendRow(headers)
        cards.forEach {
            appendRow(listOf(it.name, it.code, it.format) + temporaryCells(it) + if (it.pinned) "1" else "")
        }
    }

    private fun temporaryCells(card: LoyaltyCard): List<String> {
        val type = card.type ?: return List(TEMPORARY_COLUMNS) { "" }
        val number = { value: Long? -> value?.let { if (type.isAmount) centsToText(it) else it.toString() }.orEmpty() }
        return listOf(
            type.name,
            number(card.total),
            number(card.remaining),
            card.expiresOn?.let { LocalDate.ofEpochDay(it).toString() }.orEmpty(),
            card.archivedAt?.let { LocalDate.ofEpochDay(epochDayOf(it)).toString() }.orEmpty(),
            if (type.isAmount) card.currency ?: DEFAULT_CURRENCY else "",
            card.customType.orEmpty()
        )
    }

    private val TemporaryType.isAmount get() = unit == BalanceUnit.AMOUNT

    private fun centsToText(cents: Long): String = "%d.%02d".format(Locale.ROOT, cents / 100, cents % 100)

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
            withTemporaryCells(
                CsvCard(
                    name = name,
                    code = code,
                    format = row.getOrNull(2)?.trim()?.uppercase(Locale.ROOT)?.ifEmpty { null },
                    pinned = row.getOrNull(PINNED_COLUMN)?.trim() == "1"
                ),
                row
            )
        }
    }

    private fun withTemporaryCells(card: CsvCard, row: List<String>): CsvCard {
        val cell = { index: Int -> row.getOrNull(index)?.trim().orEmpty() }
        val typeName = cell(3).uppercase(Locale.ROOT).ifEmpty { return card }
        val type = TemporaryType.entries.firstOrNull { it.name == typeName } ?: TemporaryType.OTHER
        val number = { text: String -> if (type.isAmount) parseCents(text) else text.toLongOrNull()?.takeIf { it > 0 } }
        val date = { text: String -> runCatching { LocalDate.parse(text) }.getOrNull() }
        val total = number(cell(4))
        val remaining = when {
            total == null -> null

            // « 0 » n'est pas un total valable, mais c'est un reste valable (carte épuisée).
            cell(5).toDoubleOrNull() == 0.0 -> 0L

            else -> (number(cell(5)) ?: total).coerceAtMost(total)
        }
        return card.copy(
            type = type,
            total = total,
            remaining = remaining,
            expiresOn = date(cell(6))?.toEpochDay(),
            archivedAt = date(cell(7))?.atTime(12, 0)?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
            currency = cell(8).uppercase(Locale.ROOT).takeIf { type.isAmount && it in CURRENCIES },
            customType = cell(9).takeIf { type == TemporaryType.OTHER && it.isNotEmpty() }
        )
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
