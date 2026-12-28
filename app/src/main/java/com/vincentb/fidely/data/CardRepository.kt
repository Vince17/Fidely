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

    /**
     * Crée ou met à jour une carte.
     * @param temporary null pour une carte de fidélité
     * @return false si un logo était demandé mais n'a pas pu être récupéré.
     */
    suspend fun save(
        existing: LoyaltyCard?,
        name: String,
        code: String,
        format: String,
        logo: LogoChoice,
        temporary: TemporaryDetails?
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

        if (existing == null) {
            dao.insert(
                LoyaltyCard(name = name, code = code, format = format, logoFile = newLogoFile)
                    .withDetails(temporary)
            )
        } else {
            // Relue en base : le nombre de consultations ou le solde ont pu changer depuis l'ouverture du formulaire.
            val current = dao.getById(existing.id) ?: existing
            dao.updateEdited(
                current.copy(name = name, code = code, format = format, logoFile = newLogoFile)
                    .withDetails(temporary),
                clearUses = temporary?.total == null || temporary.type.unit != current.type?.unit
            )
        }
        refreshWidget()
        return logoOk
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
                customType = null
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
            customType = details.customType
        )
    }

    data class ImportResult(val imported: Int, val duplicates: Int, val invalid: Int)

    /** Écrit toutes les cartes, leur historique et leurs logos dans [out]. Renvoie le nombre de cartes. */
    suspend fun export(out: OutputStream, headers: List<String>): Int = withContext(Dispatchers.IO) {
        val cards = dao.getAll().map { card ->
            card.copy(logoFile = card.logoFile?.takeIf { LogoStore.file(appContext, it).exists() })
        }
        val logoFiles = cards.mapNotNull { it.logoFile }.distinct()
        CardsArchive.write(
            out = out,
            csv = CardsCsv.write(cards, dao.getAllUses().groupBy { it.cardId }, headers),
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
            val knownCodes = dao.getAll().map { it.code }.toSet()
            // Deux cartes de l'export peuvent avoir le même numéro ; hors export complet, c'est une ligne en double.
            val distinctRows = rows.distinctBy { if (it.createdAt != null) it else it.code }
            val newRows = distinctRows.filterNot { it.code in knownCodes }
            val valid = newRows.mapNotNull { row -> formatOf(row)?.let { row to it } }

            val logoFiles = openArchive?.let { saveLogos(valid.map { (row, _) -> row }, it) }.orEmpty()
            val ids = try {
                dao.insertAll(valid.map { (row, format) -> row.toCard(format, logoFiles[row]) to row.uses })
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
        pinned = pinned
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
