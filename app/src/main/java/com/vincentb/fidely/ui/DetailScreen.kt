package com.vincentb.fidely.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vincentb.fidely.CardsApp
import com.vincentb.fidely.R
import com.vincentb.fidely.barcode.BarcodeRenderer
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.logo.CardColors
import com.vincentb.fidely.logo.LogoColors
import com.vincentb.fidely.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class DetailViewModel(app: Application, savedState: SavedStateHandle) : AndroidViewModel(app) {
    private val repository = (app as CardsApp).repository
    private val cardId: Long = savedState.get<Long>("cardId") ?: -1L

    val card: StateFlow<LoyaltyCard?> = repository.observeById(cardId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val settings: StateFlow<AppSettings> = (app as CardsApp).settings.settings

    /** Couleur dominante du logo (ARGB), null si pas de logo ou pas de couleur exploitable. */
    val logoColor: StateFlow<Int?> = card
        .map { c -> c?.let { it.logoFile to it.name } }
        .distinctUntilChanged()
        .map { pair ->
            // Même règle que les tuiles de l'accueil et du widget : couleur du logo, sinon couleur tirée du nom.
            pair?.let { (file, name) -> file?.let { LogoColors.dominant(app, it) } ?: CardColors.fallback(name) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Consultation précédente (avant celle en cours), pour l'écran d'informations. */
    private val _previousUse = MutableStateFlow<Long?>(null)
    val previousUse: StateFlow<Long?> = _previousUse.asStateFlow()

    init {
        // Une ouverture = une consultation. Le ViewModel survit aux rotations : pas de double comptage.
        viewModelScope.launch {
            _previousUse.value = repository.getById(cardId)?.lastUsedAt
            repository.markUsed(cardId)
        }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            card.value?.let { repository.delete(it) }
            onDone()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(onBack: () -> Unit, onEdit: (Long) -> Unit, viewModel: DetailViewModel = viewModel()) {
    val card by viewModel.card.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val previousUse by viewModel.previousUse.collectAsStateWithLifecycle()
    val logoColor by viewModel.logoColor.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }

    // Luminosité à fond tant que cet écran est affiché (pour que la caisse lise bien le code).
    if (settings.maxBrightness) FullBrightnessWhileVisible()

    // Sans plein écran en paysage, la fiche reste en portrait
    if (!settings.landscapeFullscreen) PortraitWhileVisible()

    // Plein écran : en tournant le téléphone (paysage, si l'option est active), ou en touchant le code.
    val rotatedFullscreen = settings.landscapeFullscreen &&
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var fullscreenRequested by rememberSaveable { mutableStateOf(false) }
    val current0 = card
    if (current0 != null && (rotatedFullscreen || fullscreenRequested)) {
        BackHandler(enabled = !rotatedFullscreen) { fullscreenRequested = false }
        FullscreenBarcode(
            card = current0,
            onTap = { if (!rotatedFullscreen) fullscreenRequested = false }
        )
        return
    }

    // Fond aux couleurs de l'enseigne : couleur majoritaire du logo, texte noir ou blanc selon le contraste.
    val brandColor = logoColor?.takeIf { settings.logoBackground }
    val targetBackground = brandColor?.let { Color(it) } ?: MaterialTheme.colorScheme.surface
    val targetContent = when {
        brandColor == null -> MaterialTheme.colorScheme.onSurface
        LogoColors.isLight(brandColor) -> Color.Black
        else -> Color.White
    }
    val background by animateColorAsState(targetBackground, label = "background")
    val contentColor by animateColorAsState(targetContent, label = "content")
    SystemBarIcons(lightBackground = targetBackground.luminance() > 0.5f)

    Scaffold(
        containerColor = background,
        contentColor = contentColor,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                    navigationIconContentColor = contentColor,
                    actionIconContentColor = contentColor
                ),
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    card?.let { c ->
                        IconButton(onClick = { showInfo = true }) {
                            Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.info))
                        }
                        IconButton(onClick = { onEdit(c.id) }) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit))
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    }
                }
            )
        }
    ) { padding ->
        val c = card
        if (c != null) {
            DetailContent(
                card = c,
                landscapeFullscreen = settings.landscapeFullscreen,
                onBarcodeClick = { fullscreenRequested = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
            )
        }
    }

    val current = card
    if (showInfo && current != null) {
        CardInfoDialog(current, previousUse, onDismiss = { showInfo = false })
    }
    if (confirmDelete && current != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_message, current.name)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete(onDone = onBack)
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun DetailContent(
    card: LoyaltyCard,
    landscapeFullscreen: Boolean,
    onBarcodeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, card.code, card.format) {
        val rendered = withContext(Dispatchers.Default) { BarcodeRenderer.render(card.code, card.format) }
        value = rendered
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            shadowElevation = 2.dp
        ) {
            LogoImage(
                card,
                Modifier
                    .size(width = 200.dp, height = 110.dp)
                    .padding(12.dp)
            )
        }

        Text(
            card.name,
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            shadowElevation = 4.dp,
            onClick = onBarcodeClick,
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(R.string.card_code_desc, card.name),
                    // Pas de lissage : des barres nettes se lisent mieux en caisse.
                    filterQuality = FilterQuality.None,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                        .aspectRatio(bmp.width.toFloat() / bmp.height)
                )
            } else {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                )
            }
        }

        CardNumber(card.code)
        Text(
            // Sans plein écran en paysage, seul le toucher reste proposé.
            stringResource(if (landscapeFullscreen) R.string.fullscreen_hint else R.string.fullscreen_hint_tap),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 24.dp)
        )
    }
}

/** Numéro de la carte, suivi d'un bouton discret pour le copier. */
@Composable
private fun CardNumber(code: String) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Même largeur que le bouton : le numéro reste centré sous le code.
        Spacer(Modifier.width(48.dp))
        Text(
            code,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false)
        )
        IconButton(onClick = { copyCardCode(context, code) }) {
            Icon(
                painterResource(R.drawable.ic_copy),
                contentDescription = stringResource(R.string.copy_number),
                tint = LocalContentColor.current.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** Date complète dans le format habituel de la langue de l'application (ex. « mercredi 18 novembre 2026 14:32 »). */
private fun formatDate(millis: Long, locale: Locale): String {
    val pattern = DateFormat.getBestDateTimePattern(locale, "EEEEdMMMMyyyyHHmm")
    return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern(pattern, locale))
        .replaceFirstChar { it.titlecase(locale) }
}

@Composable
private fun CardInfoDialog(card: LoyaltyCard, previousUse: Long?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Info, contentDescription = null) },
        title = { Text(card.name, textAlign = TextAlign.Center) },
        text = {
            val locale = LocalConfiguration.current.locales[0]
            val resources = LocalResources.current
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                InfoRow(stringResource(R.string.info_added), formatDate(card.createdAt, locale))
                InfoRow(
                    stringResource(R.string.info_uses),
                    resources.getQuantityString(R.plurals.info_uses_count, card.useCount, card.useCount)
                )
                InfoRow(
                    stringResource(R.string.info_previous),
                    previousUse?.let { formatDate(it, locale) } ?: stringResource(R.string.info_first)
                )
                InfoRow(stringResource(R.string.info_format), barcodeFormatLabel(card.format))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Code seul, en plein écran sur fond blanc, sur toute la largeur hors encoche ; barres système masquées
 * (un glissement depuis le bord les fait réapparaître temporairement).
 */
@Composable
private fun FullscreenBarcode(card: LoyaltyCard, onTap: () -> Unit) {
    val bitmap by produceState<Bitmap?>(initialValue = null, card.code, card.format) {
        val rendered = withContext(Dispatchers.Default) { BarcodeRenderer.render(card.code, card.format, 2048) }
        value = rendered
    }
    HideSystemBars()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTap
            )
            // Le fond blanc couvre tout l'écran, mais le code évite l'encoche de la caméra frontale.
            .windowInsetsPadding(WindowInsets.displayCutout)
            .padding(horizontal = 12.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        bitmap?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = stringResource(R.string.card_code_desc, card.name),
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.None,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun HideSystemBars() {
    val view = LocalView.current
    val window = LocalContext.current.findActivity()?.window ?: return
    DisposableEffect(Unit) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

/** Icônes sombres ou claires dans les barres système selon le fond de l'écran ; état d'origine restauré ensuite. */
@Composable
private fun SystemBarIcons(lightBackground: Boolean) {
    val view = LocalView.current
    val window = LocalContext.current.findActivity()?.window ?: return
    DisposableEffect(lightBackground) {
        val controller = WindowCompat.getInsetsController(window, view)
        val previousStatus = controller.isAppearanceLightStatusBars
        val previousNavigation = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars = lightBackground
        controller.isAppearanceLightNavigationBars = lightBackground
        onDispose {
            controller.isAppearanceLightStatusBars = previousStatus
            controller.isAppearanceLightNavigationBars = previousNavigation
        }
    }
}

/** Force la luminosité écran au maximum et garde l'écran allumé, puis restaure l'état d'origine. */
@Composable
private fun FullBrightnessWhileVisible() {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val window = context.findActivity()?.window
        if (window != null) {
            val params = window.attributes
            params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
            window.attributes = params
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (window != null) {
                val params = window.attributes
                params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = params
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
}

/** Bloque l'écran en portrait, puis rend la rotation libre en quittant l'écran. */
// Blocage voulu : il découle d'un réglage choisi par l'utilisateur et ne concerne que cet écran.
@SuppressLint("SourceLockedOrientationActivity")
@Composable
private fun PortraitWhileVisible() {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose {
            // Activité recréée par la rotation elle-même : garder le blocage, sinon l'écran basculerait en boucle.
            if (!activity.isChangingConfigurations) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
