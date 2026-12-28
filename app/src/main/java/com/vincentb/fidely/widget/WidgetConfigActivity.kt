package com.vincentb.fidely.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vincentb.fidely.CardsApp
import com.vincentb.fidely.ui.LoyaltyTheme
import com.vincentb.fidely.ui.WidgetSettingsScreen

/**
 * Écran de configuration du widget : ouvert à l'ajout du widget, et (Android 12+) par un appui long
 * sur le widget → « Paramètres du widget ». Les réglages sont communs à tous les widgets ; seuls ceux qui
 * concernent le widget ouvert sont affichés.
 */
class WidgetConfigActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val widgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        // Les réglages sont enregistrés au fil de l'eau : même un retour arrière valide l'ajout du widget.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))

        val temporary = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider?.className ==
            TemporaryWidgetReceiver::class.java.name

        val settingsRepository = (application as CardsApp).settings
        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle()
            LoyaltyTheme(settings) {
                WidgetSettingsScreen(onDone = { finish() }, temporary = temporary)
            }
        }
    }
}
