package com.vincentb.fidely.logo

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray

/** Un logo proposé pour une enseigne. */
data class LogoCandidate(
    val title: String,
    val subtitle: String?,
    val imageUrl: String,
    val kind: LogoKind = LogoKind.LOGO,
)

/** Variante Brandfetch : logo complet (souvent horizontal) ou icône carrée. */
enum class LogoKind { LOGO, ICON }

/** Choix de logo fait par l'utilisateur dans le formulaire. */
sealed interface LogoChoice {
    /** Pas de logo : on affichera les initiales. */
    data object None : LogoChoice

    /** On garde le logo actuel de la carte (modification). */
    data object Keep : LogoChoice

    /** Logo trouvé par la recherche. */
    data class Remote(val url: String) : LogoChoice

    /** Image choisie dans la galerie. */
    data class Local(val uri: Uri) : LogoChoice
}

/**
 * Recherche de logo par nom d'enseigne via Brandfetch :
 *  1. Brand Search API : nom saisi → enseignes correspondantes et leur domaine (ex. « carrefour.fr »).
 *  2. Pour chaque enseigne, on propose l'icône et le logo complet, en PNG, servis par le CDN Brandfetch.
 *  3. Si l'utilisateur saisit directement un domaine, on propose les images de ce domaine.
 *
 * L'image choisie est ensuite téléchargée et stockée par [LogoStore].
 * Nécessite un client ID Brandfetch (gratuit), défini dans local.properties : brandfetch.clientId=…
 */
class LogoSearch(
    private val http: OkHttpClient,
    private val clientId: String,
) {
    /** Faux si aucun client ID n'a été configuré : la recherche ne renvoie alors rien. */
    val isConfigured: Boolean get() = clientId.isNotBlank()

    suspend fun search(query: String): List<LogoCandidate> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2 || !isConfigured) return@withContext emptyList()

        val results = mutableListOf<LogoCandidate>()

        domainOf(q)?.let { domain -> results += candidatesFor(domain, domain) }

        try {
            for ((name, domain) in searchBrands(q)) {
                results += candidatesFor(name, domain)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Réseau indisponible, quota dépassé ou réponse inattendue : on renvoie ce qu'on a.
        }

        results.distinctBy { it.imageUrl }
    }

    /** Enseignes trouvées par Brandfetch pour ce nom : paires (nom, domaine), les plus pertinentes d'abord. */
    private fun searchBrands(query: String): List<Pair<String, String>> {
        val url = SEARCH_API.toHttpUrl().newBuilder()
            .addPathSegment(query)
            .addQueryParameter("c", clientId)
            .build()
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        val body = http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            response.body?.string() ?: return emptyList()
        }
        val array = JSONArray(body)
        return (0 until array.length())
            .map { array.getJSONObject(it) }
            .mapNotNull { brand ->
                val domain = brand.optString("domain").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                brand.optString("name").ifBlank { domain } to domain
            }
            .distinctBy { it.second }
            .take(MAX_BRANDS)
    }

    /** L'icône d'abord (quasi toujours disponible), puis le logo complet. */
    private fun candidatesFor(name: String, domain: String) = listOf(
        LogoCandidate(name, domain, imageUrl(domain, "icon"), LogoKind.ICON),
        LogoCandidate(name, domain, imageUrl(domain, "logo"), LogoKind.LOGO),
    )

    /**
     * Image PNG du CDN Brandfetch, limitée à 512 px (la taille stockée par [LogoStore]).
     * « fallback/404 » : pas d'image générique si l'enseigne n'en a pas, le téléchargement échoue proprement.
     */
    private fun imageUrl(domain: String, type: String): String =
        "$CDN/domain/${Uri.encode(domain)}/w/$SIZE/h/$SIZE/fallback/404/$type.png?c=${Uri.encode(clientId)}"

    private fun domainOf(text: String): String? =
        DOMAIN_REGEX.matchEntire(text)?.groupValues?.get(1)?.lowercase()

    private companion object {
        const val SEARCH_API = "https://api.brandfetch.io/v2/search"
        const val CDN = "https://cdn.brandfetch.io"
        const val SIZE = 512
        const val MAX_BRANDS = 4
        val DOMAIN_REGEX =
            Regex("""^(?:https?://)?(?:www\.)?((?:[a-z0-9-]+\.)+[a-z]{2,})(?:/.*)?$""", RegexOption.IGNORE_CASE)
    }
}
