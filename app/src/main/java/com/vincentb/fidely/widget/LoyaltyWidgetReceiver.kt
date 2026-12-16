package com.vincentb.fidely.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.compose
import com.vincentb.fidely.CardsApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/** Délai max du rendu direct : au-delà, on laisse la session Glance (WorkManager) prendre le relais. */
private const val SNAPSHOT_TIMEOUT_MS = 8_000L

class LoyaltyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LoyaltyWidget()

    /**
     * Glance dessine le widget dans un Worker (WorkManager). Si l'application n'a pas été ouverte
     * depuis longtemps, Android la classe dans un bucket « rare »/« restreint » et diffère ces
     * Workers de plusieurs heures : après un redémarrage ou une mise à jour, le launcher affiche
     * alors l'initialLayout (« Chargement… ») indéfiniment.
     *
     * En plus de la session Glance, on calcule donc tout de suite un instantané du widget
     * (sans WorkManager) et on le pousse directement à l'AppWidgetManager.
     */
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)

        val app = context.applicationContext as CardsApp
        val glanceManager = GlanceAppWidgetManager(app)
        app.appScope.launch {
            appWidgetIds.forEach { appWidgetId ->
                try {
                    val views = withTimeoutOrNull(SNAPSHOT_TIMEOUT_MS.milliseconds) {
                        glanceAppWidget.compose(app, glanceManager.getGlanceIdBy(appWidgetId))
                    }
                    if (views != null) appWidgetManager.updateAppWidget(appWidgetId, views)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Rendu direct du widget $appWidgetId impossible", e)
                }
            }
        }
    }

    private companion object {
        const val TAG = "LoyaltyWidgetReceiver"
    }
}
