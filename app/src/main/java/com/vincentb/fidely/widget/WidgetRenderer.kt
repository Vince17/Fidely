package com.vincentb.fidely.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/** Délai max du rendu d'un widget. */
private const val RENDER_TIMEOUT_MS = 8_000L

private const val TAG = "WidgetRenderer"

/**
 * Dessin du widget.
 *
 * Normalement, Glance dessine le widget dans une session lancée par WorkManager. Celle-ci peut
 * démarrer avec des dizaines de secondes de retard, voire plusieurs heures après un redémarrage
 * si l'application est dans un bucket « rare »/« restreint » (widget bloqué sur « Chargement… »).
 *
 * À partir d'Android 12L (API 32), Glance intègre les cartes de la grille directement dans les
 * RemoteViews : un rendu direct ([GlanceAppWidget.compose]) se suffit à lui-même. On dessine
 * alors le widget nous-mêmes, immédiatement, et on ne démarre plus de session Glance.
 *
 * Il ne faut jamais mélanger les deux : la session et le rendu direct numérotent chacun de leur
 * côté les structures d'affichage. Le launcher peut alors réappliquer un rendu sur une structure
 * qui ne correspond plus, et le widget disparaît jusqu'au rendu complet suivant.
 *
 * Avant l'API 32, la grille est servie par un service lié à la session Glance : on garde donc
 * Glance seul (plus lent, mais fiable).
 */
internal object WidgetRenderer {

    val isDirectRenderSupported: Boolean
        get() = Build.VERSION.SDK_INT > Build.VERSION_CODES.S

    /** Glance n'accepte qu'une composition à la fois pour un même identifiant de widget. */
    private val mutex = Mutex()

    /** Redessine tous les widgets posés (après un changement de cartes ou de réglages). */
    suspend fun refreshAll(context: Context) {
        val app = context.applicationContext
        if (isDirectRenderSupported) {
            render(app, widgetIds(app, LoyaltyWidgetReceiver::class.java), LoyaltyWidget())
            render(app, widgetIds(app, TemporaryWidgetReceiver::class.java), TemporaryWidget())
        } else {
            runCatching { LoyaltyWidget().updateAll(app) }
            runCatching { TemporaryWidget().updateAll(app) }
        }
    }

    private fun widgetIds(context: Context, receiver: Class<out CardsWidgetReceiver>): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, receiver))

    /** Rendu direct, sans session Glance ; à n'utiliser que si [isDirectRenderSupported]. */
    suspend fun render(context: Context, appWidgetIds: IntArray, widget: GlanceAppWidget) = mutex.withLock {
        val app = context.applicationContext
        val appWidgetManager = AppWidgetManager.getInstance(app)
        val glanceManager = GlanceAppWidgetManager(app)
        appWidgetIds.forEach { appWidgetId ->
            try {
                val views = withTimeoutOrNull(RENDER_TIMEOUT_MS.milliseconds) {
                    // Les options doivent être passées explicitement : sans elles, compose()
                    // utilise un Bundle vide et Glance retombe sur la taille minimale du
                    // widget (cartes écrasées en hauteur) au lieu de sa taille réelle.
                    widget.compose(
                        app,
                        glanceManager.getGlanceIdBy(appWidgetId),
                        options = appWidgetManager.getAppWidgetOptions(appWidgetId)
                    )
                }
                if (views != null) {
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                } else {
                    Log.w(TAG, "Rendu du widget $appWidgetId trop long, abandonné")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Rendu du widget $appWidgetId impossible", e)
            }
        }
    }
}
