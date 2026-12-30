package com.vincentb.fidely.data

import android.content.Context
import com.vincentb.fidely.BuildConfig
import com.vincentb.fidely.barcode.BarcodeRenderer
import com.vincentb.fidely.logo.LogoChoice
import com.vincentb.fidely.logo.LogoSearch
import com.vincentb.fidely.logo.LogoStore
import com.vincentb.fidely.widget.WidgetRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId

/** Jour local (jours depuis 1970) d'une date en millisecondes. */
fun epochDayOf(millis: Long): Long =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

class CardRepository(context: Context, private val dao: CardDao, http: OkHttpClient) {
    private val appContext = context.applicationContext
    private val logos = LogoStore(appContext, http)
    val logoSearch = LogoSearch(http, BuildConfig.BRANDFETCH_CLIENT_ID)

    /** Tâches qui doivent survivre à l'écran qui les lance (recherche des logos après un import). */
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun observeAll(): Flow<List<LoyaltyCard>> = dao.observeAll()

    fun observeById(id: Long): Flow<LoyaltyCard?> = dao.observeById(id)

    suspend fun getById(id: Long): LoyaltyCard? = dao.getById(id)

    suspend fun markUsed(id: Long) = dao.markUsed(id, System.currentTimeMillis())

    /** Le widget est redessiné : il peut être trié par nombre de consultations. */
    suspend fun setUseCount(id: Long, count: Int) {
        dao.setUseCount(id, count)
        refreshWidgetLater()
    }

    /** Sans effet sur le widget : pas besoin de le redessiner. */
    suspend fun setPinned(id: Long, pinned: Boolean) = dao.setPinned(id, pinned)

    fun observeUses(cardId: Long): Flow<List<CardUse>> = dao.observeUses(cardId)

    /** Décompte [amount] (centimes ou nombre). Renvoie faux si le solde est insuffisant. */
    suspend fun use(cardId: Long, amount: Long): Boolean = dao.use(cardId, amount, System.currentTimeMillis())
        .also { if (it) refreshWidgetLater() }

    suspend fun undoLastUse(cardId: Long) {
        dao.undoLastUse(cardId)
        refreshWidgetLater()
    }

    suspend fun archive(cardId: Long) {
        dao.archive(cardId, System.currentTimeMillis())
        refreshWidgetLater()
    }

    /** Renvoie vrai si la dernière utilisation a dû être annulée (carte épuisée). */
    suspend fun restore(cardId: Long): Boolean = dao.restore(cardId, LocalDate.now().toEpochDay())
        .also { refreshWidgetLater() }

    suspend fun archiveExpired() {
        val archived = dao.archiveExpired(LocalDate.now().toEpochDay(), System.currentTimeMillis())
        if (archived > 0) refreshWidgetLater()
    }

    /** Cartes archivées depuis au moins [retention]. */
    private suspend fun overdueCards(retention: Period): List<LoyaltyCard> =
        dao.getTemporaryCards().filter { card -> card.daysBeforeDeletion(retention)?.let { it <= 0 } == true }

    suspend fun countOverdue(retention: Period): Int = overdueCards(retention).size

    /** Supprime définitivement les cartes archivées depuis trop longtemps ; elles ne sont déjà plus dans le widget. */
    suspend fun deleteOverdue(retention: Period) = overdueCards(retention).forEach { card ->
        dao.delete(card)
        card.logoFile?.let { logos.delete(it) }
    }

    fun observeTickets(cardId: Long): Flow<List<Ticket>> = dao.observeTickets(cardId)

    suspend fun getTickets(cardId: Long): List<Ticket> = dao.getTickets(cardId)

    /** Marque un billet comme utilisé ; renvoie vrai si c'était le dernier de la carte, alors archivée. */
    suspend fun useTicket(ticketId: Long): Boolean =
        dao.useTicket(ticketId, LocalDate.now().toEpochDay(), System.currentTimeMillis())
            .also { refreshWidgetLater() }

    suspend fun unuseTicket(ticketId: Long) {
        dao.unuseTicket(dao.getTicket(ticketId) ?: return, LocalDate.now().toEpochDay())
        refreshWidgetLater()
    }

    /**
     * Carte active du même nom et du même type où ranger de nouveaux billets, null s'il n'y en a pas. Un carnet de
     * chèques doit aussi avoir le même montant et la même devise.
     */
    suspend fun findSameStore(name: String, details: TemporaryDetails): LoyaltyCard? = dao.getTemporaryCards()
        .filter { !it.isArchived && it.canGroupWith(LoyaltyCard(name = name, code = "").withDetails(details)) }
        .filter { it.type == details.type && it.customType == details.customType }
        .filter { it.name.trim().equals(name.trim(), ignoreCase = true) }
        .minWithOrNull(BY_EXPIRY)

    /** Billets de la carte ; son propre code si elle n'en a qu'un. */
    private suspend fun ticketsOf(card: LoyaltyCard): List<Ticket> =
        if (card.hasTickets) dao.getTickets(card.id) else listOf(card.toTicket())

    suspend fun addTickets(cardId: Long, tickets: List<Ticket>) {
        val card = dao.getById(cardId) ?: return
        dao.saveWithTickets(card, ticketsOf(card) + tickets, LocalDate.now().toEpochDay(), System.currentTimeMillis())
        refreshWidget()
    }

    /** De quoi annuler un regroupement. */
    class Grouping(val before: LoyaltyCard, val others: List<LoyaltyCard>, val tickets: List<Ticket>)

    /**
     * Réunit les billets de plusieurs cartes sur la première. Si leurs noms diffèrent, chacun devient un groupe.
     * Les logos des cartes retirées restent sur le téléphone jusqu'à [forgetGrouping].
     */
    suspend fun group(cardId: Long, otherIds: Collection<Long>): Grouping? {
        val card = dao.getById(cardId) ?: return null
        val others = otherIds.mapNotNull { dao.getById(it) }.sortedWith(BY_AGE)
        if (others.isEmpty()) return null
        val all = listOf(card) + others
        val sameName = all.distinctBy { it.name.trim().lowercase() }.size == 1
        val tickets = all.flatMap { source ->
            ticketsOf(source).map { if (sameName) it else it.copy(groupName = it.groupName ?: source.name.trim()) }
        }
        val grouping = Grouping(card, others, all.flatMap { dao.getTickets(it.id) })
        dao.group(
            card,
            others,
            // Les cartes retirées emportent leurs billets : ils sont recréés sur la première.
            tickets.map { it.copy(id = 0) },
            LocalDate.now().toEpochDay(),
            System.currentTimeMillis()
        )
        refreshWidgetLater()
        return grouping
    }

    suspend fun undoGrouping(grouping: Grouping) {
        dao.ungroup(grouping.before, grouping.others, grouping.tickets)
        refreshWidgetLater()
    }

    /** Le regroupement ne sera plus annulé : les logos des cartes retirées ne servent plus. */
    fun forgetGrouping(grouping: Grouping) {
        backgroundScope.launch { grouping.others.forEach { card -> card.logoFile?.let { logos.delete(it) } } }
    }

    /**
     * Crée ou met à jour une carte.
     * @param temporary null pour une carte de fidélité
     * @param tickets les billets de la carte si elle en réunit plusieurs, vide si elle n'a qu'un code
     * @return false si un logo était demandé mais n'a pas pu être récupéré.
     */
    suspend fun save(
        existing: LoyaltyCard?,
        name: String,
        code: String,
        format: String,
        logo: LogoChoice,
        temporary: TemporaryDetails?,
        tickets: List<Ticket> = emptyList()
    ): Boolean {
        var logoOk = true
        val newLogoFile: String? = when (logo) {
            LogoChoice.None -> null

            LogoChoice.Keep -> existing?.logoFile

            is LogoChoice.Remote -> logos.saveFromUrl(logo.url)
                .also { if (it == null) logoOk = false } ?: existing?.logoFile

            is LogoChoice.Local -> logos.saveFromUri(logo.uri)
                .also { if (it == null) logoOk = false } ?: existing?.logoFile
        }

        val oldFile = existing?.logoFile
        if (oldFile != null && oldFile != newLogoFile) logos.delete(oldFile)

        if (tickets.isNotEmpty() && temporary != null) {
            val current = (existing?.let { dao.getById(it.id) ?: it } ?: LoyaltyCard(name = name, code = code)).copy(
                name = name,
                logoFile = newLogoFile,
                type = temporary.type,
                customType = temporary.customType
            )
            dao.saveWithTickets(
                // Le formulaire donne le montant d'un chèque, la carte porte celui du carnet.
                if (temporary.type.unit == BalanceUnit.AMOUNT) {
                    current.copy(
                        total = temporary.total?.times(tickets.size),
                        ticketCount = tickets.size,
                        currency = temporary.currency
                    )
                } else {
                    current
                },
                tickets,
                LocalDate.now().toEpochDay(),
                System.currentTimeMillis()
            )
        } else if (existing == null) {
            dao.insert(
                LoyaltyCard(name = name, code = code, format = format, logoFile = newLogoFile)
                    .withDetails(temporary)
            )
        } else {
            // Relue en base : le nombre de consultations ou le solde ont pu changer depuis l'ouverture du formulaire.
            val current = (dao.getById(existing.id) ?: existing).withoutTickets()
            dao.updateEdited(
                current.copy(name = name, code = code, format = format, logoFile = newLogoFile)
                    .withDetails(temporary),
                clearUses = temporary?.total == null || temporary.type.unit != current.type?.unit
            )
        }
        refreshWidget()
        return logoOk
    }

    /** Carte ramenée à un seul code : le compte des billets n'a plus de sens, ni l'archivage qui en découlait. */
    private fun LoyaltyCard.withoutTickets(): LoyaltyCard = if (!hasTickets) {
        this
    } else {
        copy(
            ticketCount = 0,
            total = null,
            remaining = null,
            archivedAt = archivedAt.takeIf { archiveReason() == ArchiveReason.MANUAL }
        )
    }

    private fun LoyaltyCard.withDetails(details: TemporaryDetails?): LoyaltyCard {
        if (details == null) {
            return copy(
                type = null,
                total = null,
                remaining = null,
                expiresOn = null,
                archivedAt = null,
                keepExpired = false,
                currency = null,
                customType = null,
                description = null
            )
        }
        // Montant corrigé : on garde ce qui a déjà été dépensé, tant qu'on décompte la même chose.
        val spent = if (type?.unit == details.type.unit && total != null && remaining != null) total - remaining else 0
        val newRemaining = details.total?.let { (it - spent).coerceAtLeast(0) }
        val expiryChanged = expiresOn != details.expiresOn
        // Carte épuisée puis rechargée, ou expirée puis prolongée : elle redevient active.
        val revived = (remaining == 0L && (newRemaining ?: 0) > 0) ||
            (
                archivedAt != null && archiveReason() == ArchiveReason.EXPIRED && expiryChanged &&
                    (details.expiresOn == null || details.expiresOn >= LocalDate.now().toEpochDay())
                )
        return copy(
            type = details.type,
            total = details.total,
            remaining = newRemaining,
            expiresOn = details.expiresOn,
            archivedAt = when {
                revived -> null

                // Total ramené à ce qui était déjà dépensé : la carte est épuisée.
                newRemaining == 0L && remaining != 0L -> System.currentTimeMillis()

                else -> archivedAt
            },
            keepExpired = keepExpired && !expiryChanged,
            currency = details.currency,
            customType = details.customType,
            description = details.description
        )
    }

    data class ImportResult(val imported: Int, val duplicates: Int, val invalid: Int)

    /** Écrit toutes les cartes, leur historique et leurs logos dans [out]. Renvoie le nombre de cartes. */
    suspend fun export(out: OutputStream, headers: List<String>): Int = withContext(Dispatchers.IO) {
        val cards = dao.getAll().map { card ->
            card.copy(logoFile = card.logoFile?.takeIf { LogoStore.file(appContext, it).exists() })
        }
        val tickets = dao.getAllTickets().groupBy { it.cardId }
        val logoFiles = cards.mapNotNull { it.logoFile }.distinct()
        CardsArchive.write(
            out = out,
            csv = CardsCsv.write(cards, dao.getAllUses().groupBy { it.cardId }, tickets, headers),
            logos = logoFiles.associateWith { name -> { LogoStore.file(appContext, name).inputStream() } }
        )
        cards.size
    }

    /**
     * Ajoute les cartes lues dans un fichier. Une carte déjà dans l'application (même numéro) est ignorée.
     *
     * @param openArchive rouvre l'archive pour y lire les logos ; null pour un simple CSV, dont les logos sont alors
     * recherchés en arrière-plan, comme lors d'un ajout manuel
     */
    suspend fun importCards(rows: List<CsvCard>, openArchive: (() -> InputStream)?): ImportResult =
        withContext(Dispatchers.IO) {
            val knownCodes = dao.getAll().map { it.code }.toSet() + dao.getAllTickets().map { it.code }
            // Deux cartes de l'export peuvent avoir le même numéro ; hors export complet, c'est une ligne en double.
            val distinctRows = rows.distinctBy { if (it.createdAt != null) it else it.code }
            val newRows = distinctRows.filterNot { it.code in knownCodes }
            val valid = newRows.mapNotNull { row -> formatOf(row)?.let { row to it } }

            val logoFiles = openArchive?.let { saveLogos(valid.map { (row, _) -> row }, it) }.orEmpty()
            val ids = try {
                dao.insertAll(
                    valid.map { (row, format) -> row.toImportedCard(format, logoFiles[row]) },
                    LocalDate.now().toEpochDay()
                )
            } catch (e: Exception) {
                logoFiles.values.forEach { logos.delete(it) }
                throw e
            }
            refreshWidget()

            // Dans une archive, une carte sans logo n'en avait pas : on n'en cherche que si le fichier manque.
            val withoutLogo = ids.zip(valid) { id, (row, _) -> id to row }
                .filter { (_, row) -> row !in logoFiles && (openArchive == null || row.logo != null) }
            if (withoutLogo.isNotEmpty()) searchLogos(withoutLogo.map { (id, row) -> id to row.name })

            ImportResult(
                imported = valid.size,
                duplicates = rows.size - newRows.size,
                invalid = newRows.size - valid.size
            )
        }

    /** Format à donner à la carte, null si son numéro ne peut pas être dessiné. */
    private fun formatOf(row: CsvCard): String? {
        // Export complet : format gardé tel quel, même quand l'application le remplace par un QR code à l'affichage.
        if (row.createdAt != null && row.format != null) {
            return row.format.takeIf { BarcodeRenderer.render(row.code, it, 64) != null }
        }
        val format = row.format
            ?.takeIf { BarcodeRenderer.renderExact(row.code, it, 64) != null }
            ?: BarcodeRenderer.guessFormat(row.code)
        return format.takeIf { BarcodeRenderer.renderExact(row.code, it, 64) != null }
    }

    /** Copie les logos de l'archive ; un fichier par carte, car supprimer une carte supprime son logo. */
    private fun saveLogos(rows: List<CsvCard>, openArchive: () -> InputStream): Map<CsvCard, String> {
        val rowsByLogo = rows.filter { it.logo != null }.groupBy { it.logo.orEmpty() }
        if (rowsByLogo.isEmpty()) return emptyMap()
        val saved = mutableMapOf<CsvCard, String>()
        // Archive abîmée : on garde les cartes et les logos déjà lus.
        runCatching {
            CardsArchive.readLogos(openArchive(), rowsByLogo.keys) { name, bytes ->
                rowsByLogo[name].orEmpty().forEach { row -> logos.saveBytes(bytes)?.let { saved[row] = it } }
            }
        }
        return saved
    }

    private fun CsvCard.toImportedCard(format: String, logoFile: String?): ImportedCard {
        // Le nombre de billets de l'export donne le montant de chacun, même si l'un d'eux est illisible.
        val card = toCard(format, logoFile).copy(ticketCount = tickets.size)
        val drawable = tickets.filter { BarcodeRenderer.render(it.code, it.format, 64) != null }.arranged()
        return when {
            tickets.isEmpty() -> ImportedCard(card, uses, emptyList())

            drawable.size > 1 -> ImportedCard(card, emptyList(), drawable)

            // Un seul billet lisible : une carte ordinaire, sans le nombre de billets mais avec le montant du chèque.
            else -> ImportedCard(
                card.copy(ticketCount = 0, total = card.ticketValue, remaining = card.ticketValue),
                emptyList(),
                emptyList()
            )
        }
    }

    private fun CsvCard.toCard(format: String, logoFile: String?) = LoyaltyCard(
        name = name,
        code = code,
        format = format,
        logoFile = logoFile,
        createdAt = createdAt ?: System.currentTimeMillis(),
        useCount = useCount,
        lastUsedAt = lastUsedAt,
        type = type,
        total = total,
        remaining = remaining,
        expiresOn = expiresOn,
        archivedAt = archivedAt,
        keepExpired = keepExpired,
        currency = currency,
        customType = customType,
        pinned = pinned,
        description = description
    )

    /** Cherche en arrière-plan le logo de cartes importées (identifiant et nom). */
    private fun searchLogos(cards: List<Pair<Long, String>>) {
        backgroundScope.launch {
            for ((id, name) in cards) {
                val url = runCatching { logoSearch.search(name).firstOrNull()?.imageUrl }.getOrNull() ?: continue
                val file = logos.saveFromUrl(url) ?: continue
                val card = dao.getById(id)
                if (card == null || card.logoFile != null) {
                    logos.delete(file)
                    continue
                }
                dao.update(card.copy(logoFile = file))
            }
            refreshWidget()
        }
    }

    suspend fun delete(card: LoyaltyCard) {
        dao.delete(card)
        card.logoFile?.let { logos.delete(it) }
        refreshWidget()
    }

    /** Sans attendre le dessin du widget, pour que l'écran réponde tout de suite. */
    private fun refreshWidgetLater() {
        backgroundScope.launch { refreshWidget() }
    }

    private suspend fun refreshWidget() {
        WidgetRenderer.refreshAll(appContext)
    }
}
