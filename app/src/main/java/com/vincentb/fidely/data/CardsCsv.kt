package com.vincentb.fidely.data

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * Une ligne du fichier CSV : nom de la carte, numéro (contenu du code-barres), format ZXing facultatif,
 * puis les champs des cartes temporaires (mêmes unités que [LoyaltyCard]) et les informations de la carte.
 *
 * @param createdAt null si le fichier n'est pas un export complet (ancien export, fichier fait à la main)
 * @param logo nom du fichier du logo dans l'archive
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
    val pinned: Boolean = false,
    val createdAt: Long? = null,
    val useCount: Int = 0,
    val lastUsedAt: Long? = null,
    val keepExpired: Boolean = false,
    val logo: String? = null,
    val uses: List<CsvUse> = emptyList(),
    val description: String? = null,
    val tickets: List<Ticket> = emptyList()
)

/** Une carte prête à être enregistrée, avec ses utilisations et ses billets. */
data class ImportedCard(val card: LoyaltyCard, val uses: List<CsvUse>, val tickets: List<Ticket>)

/** Une utilisation de carte temporaire, comme [CardUse]. */
data class CsvUse(val amount: Long, val usedAt: Long)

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
 * `Type;Total;Restant;Expiration;Archivage;Devise;Type personnalisé` (montants à point décimal), puis pour toutes
 * `Épinglée;Ajout;Consultations;Dernière consultation;Gardée après expiration;Logo;Utilisations;
 * Description;Billets`.
 * Oui = 1, sinon vide. Expiration : AAAA-MM-JJ ; autres dates : instant ISO 8601 complet, pour tout restituer à
 * l'identique. Utilisations : `montant@instant`, séparées par des espaces.
 * Billets : un par ligne dans la cellule, `numéro,format,nom,groupe,description,expiration,utilisé le`.
 * Séparateur « ; » (celui qu'Excel attend en français), UTF-8 avec BOM
 * pour qu'Excel affiche bien les accents. À l'import, on accepte aussi « , » et la tabulation,
 * avec ou sans ligne d'en-tête, et une 3e colonne absente (le format est alors deviné).
 */
object CardsCsv {

    private const val SEPARATOR = ';'
    private const val TEMPORARY_COLUMNS = 7
    private const val PINNED_COLUMN = 3 + TEMPORARY_COLUMNS
    private const val CREATED_COLUMN = PINNED_COLUMN + 1
    private const val TICKET_SEPARATOR = ','
    private const val BOM = '\uFEFF'

    /** Mots reconnus comme en-tête de la colonne « numéro », dans toutes les langues de l'application. */
    private val NUMBER_HEADERS = setOf("numero", "number", "nummer", "code", "codigo", "codice", "barcode")

    /** @param uses utilisations par identifiant de carte, dans l'ordre où elles ont été enregistrées */
    fun write(
        cards: List<LoyaltyCard>,
        uses: Map<Long, List<CardUse>>,
        tickets: Map<Long, List<Ticket>>,
        headers: List<String>
    ): String = buildString {
        append(BOM)
        appendRow(headers)
        cards.forEach {
            appendRow(
                listOf(it.name, it.code, it.format) + temporaryCells(it) + infoCells(it, uses[it.id].orEmpty()) +
                    listOf(it.description.orEmpty(), ticketsToText(tickets[it.id].orEmpty()))
            )
        }
    }

    private fun ticketsToText(tickets: List<Ticket>): String = tickets.joinToString("\n") { ticket ->
        listOf(
            ticket.code,
            ticket.format,
            ticket.label.orEmpty(),
            ticket.groupName.orEmpty(),
            ticket.description.orEmpty(),
            ticket.expiresOn?.let { LocalDate.ofEpochDay(it).toString() }.orEmpty(),
            instantToText(ticket.usedAt)
        ).joinToString(TICKET_SEPARATOR.toString()) { escape(it) }
    }

    private fun textToTickets(text: String): List<Ticket> = parse(text, TICKET_SEPARATOR).mapNotNull { row ->
        val cell = { index: Int -> row.getOrNull(index)?.trim()?.ifEmpty { null } }
        Ticket(
            code = row[0].ifEmpty { return@mapNotNull null },
            format = cell(1) ?: return@mapNotNull null,
            label = cell(2),
            groupName = cell(3),
            description = cell(4),
            expiresOn = cell(5)?.let { textToDate(it) }?.toEpochDay(),
            usedAt = cell(6)?.let { textToInstant(it) }
        )
    }

    private fun textToDate(text: String): LocalDate? = runCatching { LocalDate.parse(text) }.getOrNull()

    private fun temporaryCells(card: LoyaltyCard): List<String> {
        val type = card.type ?: return List(TEMPORARY_COLUMNS) { "" }
        val number = { value: Long? -> value?.let { numberToText(type, it) }.orEmpty() }
        return listOf(
            type.name,
            number(card.total),
            number(card.remaining),
            card.expiresOn?.let { LocalDate.ofEpochDay(it).toString() }.orEmpty(),
            instantToText(card.archivedAt),
            if (type.isAmount) card.currency ?: DEFAULT_CURRENCY else "",
            card.customType.orEmpty()
        )
    }

    private fun infoCells(card: LoyaltyCard, uses: List<CardUse>): List<String> = listOf(
        flag(card.pinned),
        instantToText(card.createdAt),
        card.useCount.toString(),
        instantToText(card.lastUsedAt),
        flag(card.keepExpired),
        card.logoFile.orEmpty(),
        card.type?.let { type ->
            uses.joinToString(" ") { "${numberToText(type, it.amount)}@${instantToText(it.usedAt)}" }
        }.orEmpty()
    )

    private fun flag(value: Boolean): String = if (value) "1" else ""

    private fun instantToText(millis: Long?): String = millis?.let { Instant.ofEpochMilli(it).toString() }.orEmpty()

    private fun textToInstant(text: String): Long? = runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()

    private fun numberToText(type: TemporaryType, value: Long): String =
        if (type.isAmount) centsToText(value) else value.toString()

    private fun textToNumber(type: TemporaryType, text: String): Long? =
        if (type.isAmount) parseCents(text) else text.toLongOrNull()?.takeIf { it > 0 }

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
            // Export complet : numéro repris tel quel, même s'il commence ou finit par un espace.
            val createdAt = row.getOrNull(CREATED_COLUMN)?.let { textToInstant(it.trim()) }
            val code = row.getOrNull(1)?.let { if (createdAt != null) it else cleanCode(it) }.orEmpty()
            if (name.isEmpty() || code.isEmpty()) return@mapNotNull null
            val card = withTemporaryCells(
                CsvCard(
                    name = name,
                    code = code,
                    format = row.getOrNull(2)?.trim()?.uppercase(Locale.ROOT)?.ifEmpty { null },
                    pinned = row.getOrNull(PINNED_COLUMN)?.trim() == "1",
                    createdAt = createdAt
                ),
                row
            )
            if (createdAt != null) withInfoCells(card, row) else card
        }
    }

    private fun withInfoCells(card: CsvCard, row: List<String>): CsvCard {
        val cell = { offset: Int -> row.getOrNull(CREATED_COLUMN + offset)?.trim().orEmpty() }
        return card.copy(
            useCount = cell(1).toIntOrNull()?.coerceAtLeast(0) ?: 0,
            lastUsedAt = textToInstant(cell(2)),
            keepExpired = cell(3) == "1",
            logo = cell(4).ifEmpty { null },
            uses = card.type?.let { type ->
                cell(5).split(' ').mapNotNull { use ->
                    val amount = textToNumber(type, use.substringBefore('@')) ?: return@mapNotNull null
                    val usedAt = textToInstant(use.substringAfter('@', "")) ?: return@mapNotNull null
                    CsvUse(amount, usedAt)
                }
            }.orEmpty(),
            description = cell(6).takeIf { card.type != null && it.isNotEmpty() },
            tickets = if (card.type != null) textToTickets(row.getOrNull(CREATED_COLUMN + 7).orEmpty()) else emptyList()
        )
    }

    private fun withTemporaryCells(card: CsvCard, row: List<String>): CsvCard {
        val cell = { index: Int -> row.getOrNull(index)?.trim().orEmpty() }
        val typeName = cell(3).uppercase(Locale.ROOT).ifEmpty { return card }
        val type = TemporaryType.entries.firstOrNull { it.name == typeName } ?: TemporaryType.OTHER
        val number = { text: String -> textToNumber(type, text) }
        val date = { text: String -> textToDate(text) }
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
            // Les anciens exports ne donnaient que le jour.
            archivedAt = textToInstant(cell(7))
                ?: date(cell(7))?.atTime(12, 0)?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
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
