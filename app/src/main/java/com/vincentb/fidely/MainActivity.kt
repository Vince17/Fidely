package com.vincentb.fidely

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vincentb.fidely.ui.AboutScreen
import com.vincentb.fidely.ui.AddEditScreen
import com.vincentb.fidely.ui.ArchiveScreen
import com.vincentb.fidely.ui.ChangelogScreen
import com.vincentb.fidely.ui.DetailScreen
import com.vincentb.fidely.ui.HomeScreen
import com.vincentb.fidely.ui.LicenseText
import com.vincentb.fidely.ui.LicenseTextScreen
import com.vincentb.fidely.ui.LicensesScreen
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

    private fun readCardId(intent: Intent?): Long? = intent?.getLongExtra(EXTRA_CARD_ID, -1L)?.takeIf { it > 0 }

    companion object {
        /** Même nom que la clé d'ActionParameters utilisée par le widget. */
        const val EXTRA_CARD_ID = "card_id"
    }
}

@Composable
private fun AppNavigation(pendingCardId: MutableState<Long?>) {
    val navController = rememberNavController()
    val cardIdArg = listOf(navArgument("cardId") { type = NavType.LongType })
    val temporaryArg = listOf(
        navArgument(ARG_TEMPORARY) {
            type = NavType.BoolType
            defaultValue = false
        }
    )

    NavHost(
        navController = navController,
        startDestination = "home",
        // Fondu habituel, sauf pour une carte ouverte depuis le widget : elle s'affiche d'emblée,
        // sans laisser apparaître la carte précédente en fondu.
        enterTransition = {
            if (targetState.openedFromWidget()) EnterTransition.None else fadeIn(tween(NAV_FADE_MS))
        },
        exitTransition = {
            if (targetState.openedFromWidget()) ExitTransition.None else fadeOut(tween(NAV_FADE_MS))
        }
    ) {
        composable("home") {
            HomeScreen(
                onAdd = { temporary -> navController.navigate("add?$ARG_TEMPORARY=$temporary") },
                onArchive = { navController.navigate("archive") },
                onOpen = { id -> navController.navigate("detail/$id") },
                onSettings = { navController.navigate("settings") }
            )
        }
        composable("settings") {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onWidgetSettings = { temporary -> navController.navigate("widget_settings?$ARG_TEMPORARY=$temporary") },
                onAbout = { navController.navigate("about") }
            )
        }
        composable("about") {
            AboutScreen(
                onBack = { navController.popBackStack() },
                onChangelog = { navController.navigate("changelog") },
                onLicenses = { navController.navigate("licenses") },
                onLicenseText = { navController.navigate("license/${it.name}") }
            )
        }
        composable("changelog") {
            ChangelogScreen(onBack = { navController.popBackStack() })
        }
        composable("licenses") {
            LicensesScreen(
                onBack = { navController.popBackStack() },
                onLicenseText = { navController.navigate("license/${it.name}") }
            )
        }
        composable("license/{$ARG_LICENSE}") { entry ->
            LicenseTextScreen(
                license = LicenseText.valueOf(entry.arguments?.getString(ARG_LICENSE)!!),
                onBack = { navController.popBackStack() }
            )
        }
        composable("widget_settings?$ARG_TEMPORARY={$ARG_TEMPORARY}", arguments = temporaryArg) { entry ->
            WidgetSettingsScreen(
                onDone = { navController.popBackStack() },
                temporary = entry.arguments?.getBoolean(ARG_TEMPORARY) == true
            )
        }
        composable("archive") {
            ArchiveScreen(
                onBack = { navController.popBackStack() },
                onOpen = { id -> navController.navigate("detail/$id") }
            )
        }
        composable("add?$ARG_TEMPORARY={$ARG_TEMPORARY}", arguments = temporaryArg) {
            AddEditScreen(onClose = { navController.popBackStack() })
        }
        composable(
            "edit/{cardId}?$ARG_TICKET={$ARG_TICKET}",
            arguments = cardIdArg + navArgument(ARG_TICKET) {
                type = NavType.LongType
                defaultValue = -1L
            }
        ) {
            AddEditScreen(onClose = { navController.popBackStack() })
        }
        composable(
            "detail/{cardId}?$ARG_FROM_WIDGET={$ARG_FROM_WIDGET}",
            arguments = cardIdArg + navArgument(ARG_FROM_WIDGET) {
                type = NavType.BoolType
                defaultValue = false
            }
        ) {
            DetailScreen(
                onBack = { navController.popBackStack() },
                onEdit = { id, ticketId -> navController.navigate("edit/$id?$ARG_TICKET=${ticketId ?: -1L}") }
            )
        }
    }

    // Ouverture directe d'une carte depuis le widget (déclaré après le NavHost : le graphe est alors prêt).
    LaunchedEffect(pendingCardId.value) {
        pendingCardId.value?.let { id ->
            navController.navigate("detail/$id?$ARG_FROM_WIDGET=true") { popUpTo("home") }
            pendingCardId.value = null
        }
    }
}

/** Durée du fondu entre écrans (valeur par défaut de navigation-compose). */
private const val NAV_FADE_MS = 700

private const val ARG_FROM_WIDGET = "fromWidget"
private const val ARG_LICENSE = "license"

/** Lu par EditViewModel : billet à modifier directement, -1 pour la carte. */
private const val ARG_TICKET = "ticketId"

/** Formulaire ouvert sur « Carte temporaire » (lu par EditViewModel), ou réglages du widget des cartes temporaires. */
private const val ARG_TEMPORARY = "temporary"

private fun NavBackStackEntry.openedFromWidget(): Boolean = arguments?.getBoolean(ARG_FROM_WIDGET) == true
