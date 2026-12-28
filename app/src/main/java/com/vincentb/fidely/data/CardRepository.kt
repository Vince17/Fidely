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
import okhttp3.OkHttpClient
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

    suspend fun exportCsv(headers: List<String>): Pair<String, Int> {
        val cards = dao.getAll()
        return CardsCsv.write(cards, headers) to cards.size
    }

    /**
     * Ajoute les cartes lues dans un CSV. Une carte déjà présente (même numéro) est ignorée.
     * Les logos sont ensuite recherchés en arrière-plan, comme lors d'un ajout manuel.
     */
    suspend fun importCsv(rows: List<CsvCard>): ImportResult {
        val knownCodes = dao.getAll().map { it.code }.toMutableSet()
        var duplicates = 0
        var invalid = 0
        val inserted = mutableListOf<Pair<Long, String>>()

        for (row in rows) {
            if (row.code in knownCodes) {
                duplicates++
                continue
            }
            val format = row.format
                ?.takeIf { BarcodeRenderer.renderExact(row.code, it, 64) != null }
                ?: BarcodeRenderer.guessFormat(row.code)
            if (BarcodeRenderer.renderExact(row.code, format, 64) == null) {
                invalid++
                continue
            }

            val id = dao.insert(
                LoyaltyCard(
                    name = row.name,
                    code = row.code,
                    format = format,
                    type = row.type,
                    total = row.total,
                    remaining = row.remaining,
                    expiresOn = row.expiresOn,
                    archivedAt = row.archivedAt,
                    currency = row.currency,
                    customType = row.customType,
                    pinned = row.pinned
                )
            )
            knownCodes += row.code
            inserted += id to row.name
        }
        refreshWidget()

        if (inserted.isNotEmpty()) {
            backgroundScope.launch {
                for ((id, name) in inserted) {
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
        return ImportResult(inserted.size, duplicates, invalid)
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
