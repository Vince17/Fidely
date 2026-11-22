package com.vincentb.fidely

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vincentb.fidely.ui.AddEditScreen
import com.vincentb.fidely.ui.DetailScreen
import com.vincentb.fidely.ui.HomeScreen
import com.vincentb.fidely.ui.LoyaltyTheme
import com.vincentb.fidely.ui.SettingsScreen
import com.vincentb.fidely.ui.WidgetSettingsScreen
import com.vincentb.fidely.ui.isDarkTheme

class MainActivity : AppCompatActivity() {

    /** Carte à ouvrir directement (clic sur le widget). Remis à null une fois consommé. */
    private val pendingCardId = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Seulement au démarrage « à froid » : après une rotation, on ne rouvre pas la carte une 2e fois.
        if (savedInstanceState == null) pendingCardId.value = readCardId(intent)
        val settingsRepository = (application as CardsApp).settings
        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle()
            val dark = settings.isDarkTheme()
            // Icônes de la barre d'état adaptées au thème choisi (qui peut différer de celui du système).
            DisposableEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            LoyaltyTheme(settings) { AppNavigation(pendingCardId) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingCardId.value = readCardId(intent)
    }

    private fun readCardId(intent: Intent?): Long? =
        intent?.getLongExtra(EXTRA_CARD_ID, -1L)?.takeIf { it > 0 }

    companion object {
        /** Même nom que la clé d'ActionParameters utilisée par le widget. */
        const val EXTRA_CARD_ID = "card_id"
    }
}

@Composable
private fun AppNavigation(pendingCardId: MutableState<Long?>) {
    val navController = rememberNavController()
    val cardIdArg = listOf(navArgument("cardId") { type = NavType.LongType })

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(
                onAdd = { navController.navigate("add") },
                onOpen = { id -> navController.navigate("detail/$id") },
                onSettings = { navController.navigate("settings") },
            )
        }
        composable("settings") {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onWidgetSettings = { navController.navigate("widget_settings") },
            )
        }
        composable("widget_settings") {
            WidgetSettingsScreen(onDone = { navController.popBackStack() })
        }
        composable("add") {
            AddEditScreen(onClose = { navController.popBackStack() })
        }
        composable("edit/{cardId}", arguments = cardIdArg) {
            AddEditScreen(onClose = { navController.popBackStack() })
        }
        composable("detail/{cardId}", arguments = cardIdArg) {
            DetailScreen(
                onBack = { navController.popBackStack() },
                onEdit = { id -> navController.navigate("edit/$id") },
            )
        }
    }

    // Ouverture directe d'une carte depuis le widget (déclaré après le NavHost : le graphe est alors prêt).
    LaunchedEffect(pendingCardId.value) {
        pendingCardId.value?.let { id ->
            navController.navigate("detail/$id") { launchSingleTop = true }
            pendingCardId.value = null
        }
    }
}
