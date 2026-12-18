package com.vincentb.fidely

import android.app.Application
import androidx.glance.appwidget.updateAll
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.vincentb.fidely.data.AppDatabase
import com.vincentb.fidely.data.CardRepository
import com.vincentb.fidely.settings.SettingsRepository
import com.vincentb.fidely.widget.LoyaltyWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlin.time.Duration.Companion.milliseconds

class CardsApp :
    Application(),
    ImageLoaderFactory {

    /**
     * Client HTTP partagé (recherche + téléchargement des logos + aperçus Coil).
     * Logos : API et CDN Brandfetch (voir logo/LogoSearch.kt).
     */
    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("User-Agent", "Fidely/${BuildConfig.VERSION_NAME}")
                        .build()
                )
            }
            .build()
    }

    val repository: CardRepository by lazy {
        CardRepository(this, AppDatabase.get(this).cardDao(), httpClient)
    }

    val settings: SettingsRepository by lazy { SettingsRepository(this) }

    /** Portée liée au processus (travaux courts lancés hors d'un écran, ex. rendu direct du widget). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        // Les widgets redessinent leur contenu dès qu'un réglage qui les concerne change
        // (fond, opacité, colonnes, nombre de cartes, tri, noms, couleur selon le logo).
        appScope.launch {
            settings.settings
                .map {
                    listOf(
                        it.widgetColor,
                        it.widgetOpacity,
                        it.widgetColumns,
                        it.widgetMaxCards,
                        it.widgetSort,
                        it.widgetShowNames,
                        it.logoBackground
                    )
                }
                .distinctUntilChanged()
                .drop(1)
                .debounce(400.milliseconds) // le curseur d'opacité envoie beaucoup de valeurs
                .collect { runCatching { LoyaltyWidget().updateAll(this@CardsApp) } }
        }
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(httpClient)
        .crossfade(true)
        .build()
}
