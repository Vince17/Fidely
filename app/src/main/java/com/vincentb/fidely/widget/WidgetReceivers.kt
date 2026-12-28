package com.vincentb.fidely.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.vincentb.fidely.CardsApp
import kotlinx.coroutines.launch

/**
 * Base des deux widgets.
 *
 * À partir de l'API 32, le widget est dessiné directement (voir [WidgetRenderer]) : on ne passe
 * pas par Glance, qui démarrerait une session concurrente. Cela couvre aussi le redémarrage du
 * téléphone et la mise à jour de l'application, après lesquels Android envoie un APPWIDGET_UPDATE.
 */
abstract class CardsWidgetReceiver(final override val glanceAppWidget: GlanceAppWidget) : GlanceAppWidgetReceiver() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (WidgetRenderer.isDirectRenderSupported) {
            renderAsync(context, appWidgetIds)
        } else {
            super.onUpdate(context, appWidgetManager, appWidgetIds)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        if (WidgetRenderer.isDirectRenderSupported) {
            renderAsync(context, intArrayOf(appWidgetId))
        } else {
            super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        }
    }

    /** goAsync garde le processus actif jusqu'à la fin du rendu (indispensable au démarrage). */
    private fun renderAsync(context: Context, appWidgetIds: IntArray) {
        val app = context.applicationContext as CardsApp
        val pendingResult = goAsync()
        app.appScope.launch {
            try {
                WidgetRenderer.render(app, appWidgetIds, glanceAppWidget)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/** Cartes de fidélité. Ne pas renommer cette classe : les widgets déjà posés y sont rattachés. */
class LoyaltyWidgetReceiver : CardsWidgetReceiver(LoyaltyWidget())

/** Cartes temporaires. */
class TemporaryWidgetReceiver : CardsWidgetReceiver(TemporaryWidget())
