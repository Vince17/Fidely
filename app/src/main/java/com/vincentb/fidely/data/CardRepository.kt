package com.vincentb.fidely.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.vincentb.fidely.BuildConfig
import com.vincentb.fidely.barcode.BarcodeRenderer
import com.vincentb.fidely.logo.LogoChoice
import com.vincentb.fidely.logo.LogoSearch
import com.vincentb.fidely.logo.LogoStore
import com.vincentb.fidely.widget.LoyaltyWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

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

    /**
     * Crée ou met à jour une carte.
     * @return false si un logo était demandé mais n'a pas pu être récupéré.
     */
    suspend fun save(existing: LoyaltyCard?, name: String, code: String, format: String, logo: LogoChoice): Boolean {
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
            dao.insert(LoyaltyCard(name = name, code = code, format = format, logoFile = newLogoFile))
        } else {
            dao.update(existing.copy(name = name, code = code, format = format, logoFile = newLogoFile))
        }
        refreshWidget()
        return logoOk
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

            val id = dao.insert(LoyaltyCard(name = row.name, code = row.code, format = format))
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

    private suspend fun refreshWidget() {
        runCatching { LoyaltyWidget().updateAll(appContext) }
    }
}
