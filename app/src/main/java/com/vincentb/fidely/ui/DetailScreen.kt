package com.vincentb.fidely.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.vincentb.fidely.data.CardUse
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.data.Ticket
import com.vincentb.fidely.data.epochDayOf
import com.vincentb.fidely.data.hasBalance
import com.vincentb.fidely.data.hasTickets
import com.vincentb.fidely.data.isArchived
import com.vincentb.fidely.data.isExpired
import com.vincentb.fidely.data.isTemporary
import com.vincentb.fidely.data.isUsed
import com.vincentb.fidely.data.numberedNames
import com.vincentb.fidely.logo.CardColors
import com.vincentb.fidely.logo.LogoColors
import com.vincentb.fidely.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class DetailViewModel(app: Application, private val savedState: SavedStateHandle) : AndroidViewModel(app) {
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

    /** Nom numéroté si d'autres cartes portent le même, null sinon. */
    val numberedName: StateFlow<String?> = repository.observeAll()
        .map { it.numberedNames()[cardId] }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Utilisations d'une carte temporaire, les plus récentes d'abord. */
    val uses: StateFlow<List<CardUse>> = repository.observeUses(cardId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Billets de la carte si elle en réunit plusieurs, vide sinon. */
    val tickets: StateFlow<List<Ticket>> = repository.observeTickets(cardId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Billet affiché : le dernier choisi, sinon le premier encore valable. */
    val selectedTicket: StateFlow<Ticket?> = combine(
        tickets,
        savedState.getStateFlow<Long?>(KEY_TICKET, null)
    ) { all, id ->
        all.firstOrNull { it.id == id }
            ?: all.firstOrNull { !it.isUsed && !it.isExpired() }
            ?: all.firstOrNull { !it.isUsed }
            ?: all.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun selectTicket(ticket: Ticket) {
        savedState[KEY_TICKET] = ticket.id
    }

    /** Marque le billet affiché comme utilisé, puis présente le suivant : même groupe d'abord. */
    fun useTicket() {
        val used = selectedTicket.value ?: return
        val left = tickets.value.filter { !it.isUsed && it.id != used.id }
        val valid = left.filterNot { it.isExpired() }.ifEmpty { left }
        val next = valid.firstOrNull { it.groupName == used.groupName } ?: valid.firstOrNull() ?: used
        viewModelScope.launch {
            val archived = repository.useTicket(used.id)
            selectTicket(next)
            _messages.send(
                Message(if (archived) R.string.used_and_archived else card.value?.type.ticketWords.used) {
                    viewModelScope.launch {
                        repository.unuseTicket(used.id)
                        selectTicket(used)
                    }
                }
            )
        }
    }

    fun unuseTicket() {
        val ticket = selectedTicket.value ?: return
        viewModelScope.launch { repository.unuseTicket(ticket.id) }
    }

    /** Message à afficher, avec l'action qui annule ce qui vient d'être fait (null : rien à annuler). */
    data class Message(@StringRes val text: Int, val undo: (() -> Unit)? = null)

    private val _messages = Channel<Message>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    /** Décompte [amount] centimes, entrées ou trajets. */
    fun use(amount: Long) {
        viewModelScope.launch {
            if (!repository.use(cardId, amount)) return@launch
            val empty = repository.getById(cardId)?.remaining == 0L
            _messages.send(
                Message(if (empty) R.string.used_and_archived else R.string.use_saved) {
                    viewModelScope.launch { repository.undoLastUse(cardId) }
                }
            )
        }
    }

    /** Billet à usage unique : une entrée s'il en a le compte, sinon simple archivage. */
    fun useOne() {
        if (card.value?.total != null) use(1) else archive(R.string.used_and_archived)
    }

    fun archive(@StringRes message: Int = R.string.card_archived) {
        viewModelScope.launch {
            repository.archive(cardId)
            _messages.send(Message(message) { viewModelScope.launch { repository.restore(cardId) } })
        }
    }

    fun restore() {
        viewModelScope.launch {
            val undone = repository.restore(cardId)
            _messages.send(Message(if (undone) R.string.restored_use_undone else R.string.restored))
        }
    }

    fun togglePin() {
        val pinned = !(card.value ?: return).pinned
        viewModelScope.launch {
            repository.setPinned(cardId, pinned)
            _messages.send(Message(if (pinned) R.string.card_pinned else R.string.card_unpinned))
        }
    }

    fun setUseCount(count: Int) {
        viewModelScope.launch { repository.setUseCount(cardId, count) }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            card.value?.let { repository.delete(it) }
            onDone()
        }
    }

    private companion object {
        const val KEY_TICKET = "ticket"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    onBack: () -> Unit,
    onEdit: (cardId: Long, ticketId: Long?) -> Unit,
    viewModel: DetailViewModel = viewModel()
) {
    val card by viewModel.card.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val previousUse by viewModel.previousUse.collectAsStateWithLifecycle()
    val logoColor by viewModel.logoColor.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var enterAmount by rememberSaveable { mutableStateOf(false) }
    val numberedName by viewModel.numberedName.collectAsStateWithLifecycle()
    val uses by viewModel.uses.collectAsStateWithLifecycle()
    val tickets by viewModel.tickets.collectAsStateWithLifecycle()
    val selectedTicket by viewModel.selectedTicket.collectAsStateWithLifecycle()
    var description by remember { mutableStateOf<TicketDescription?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(Unit) {
        // Le dernier message remplace le précédent, sans file d'attente.
        viewModel.messages.collectLatest { message ->
            val result = snackbar.showSnackbar(
                message = resources.getString(message.text),
                actionLabel = message.undo?.let { resources.getString(R.string.undo) },
                duration = if (message.undo != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) message.undo?.invoke()
        }
    }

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
            card = selectedTicket?.takeIf { current0.hasTickets }
                ?.let { current0.copy(code = it.code, format = it.format) } ?: current0,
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
        snackbarHost = { SnackbarHost(snackbar) },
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
                        IconButton(onClick = { onEdit(c.id, null) }) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit))
                        }
                        // Un billet à usage unique a déjà « Marquer comme utilisé ».
                        if (c.hasBalance && !c.isArchived) {
                            IconButton(onClick = { viewModel.archive() }) {
                                Icon(
                                    painterResource(R.drawable.ic_archive),
                                    contentDescription = stringResource(R.string.archive)
                                )
                            }
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                        }
                        // Une carte archivée n'est plus sur l'accueil ; elle retrouve son épingle si on la restaure.
                        if (!c.isArchived) {
                            IconButton(onClick = viewModel::togglePin) {
                                Icon(
                                    painterResource(pinIcon(c.pinned)),
                                    contentDescription = stringResource(if (c.pinned) R.string.unpin else R.string.pin)
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        val c = card
        val ticket = selectedTicket
        if (c != null && c.isTemporary && (ticket != null || !c.hasTickets)) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        // Le panneau touche le bas de l'écran quand tout tient, et suit le contenu sinon.
                        .heightIn(min = maxHeight)
                ) {
                    if (c.hasTickets && ticket != null) {
                        val showDescription = { t: Ticket ->
                            description = TicketDescription(
                                title = t.label
                                    ?: resources.getString(c.type.ticketWords.defaultName, t.position + 1),
                                group = t.groupName,
                                text = t.description.orEmpty(),
                                ticketId = t.id
                            )
                        }
                        TicketsContent(
                            card = c,
                            name = numberedName ?: c.name,
                            tickets = tickets,
                            selected = ticket,
                            background = background,
                            onSelect = viewModel::selectTicket,
                            onShowDescription = showDescription,
                            onBarcodeClick = { fullscreenRequested = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = padding.calculateTopPadding())
                        )
                        TicketsPanel(
                            card = c,
                            tickets = tickets,
                            selected = ticket,
                            onSelect = viewModel::selectTicket,
                            onUse = viewModel::useTicket,
                            onUnuse = viewModel::unuseTicket,
                            onRestore = viewModel::restore,
                            onShowDescription = showDescription
                        )
                        return@Column
                    }
                    DetailContent(
                        card = c,
                        name = numberedName ?: c.name,
                        landscapeFullscreen = settings.landscapeFullscreen,
                        onBarcodeClick = { fullscreenRequested = true },
                        compact = true,
                        onShowDescription = {
                            description = TicketDescription(
                                title = numberedName ?: c.name,
                                group = null,
                                text = c.description.orEmpty(),
                                ticketId = null
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = padding.calculateTopPadding())
                    )
                    TemporaryPanel(
                        card = c,
                        uses = uses,
                        onUseAmount = { enterAmount = true },
                        onUseOne = viewModel::useOne,
                        onRestore = viewModel::restore
                    )
                }
            }
        } else if (c != null && !c.isTemporary) {
            DetailContent(
                card = c,
                name = numberedName ?: c.name,
                landscapeFullscreen = settings.landscapeFullscreen,
                onBarcodeClick = { fullscreenRequested = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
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
    if (enterAmount && current != null) {
        UseAmountSheet(
            card = current,
            name = numberedName ?: current.name,
            onUse = {
                enterAmount = false
                viewModel.use(it)
            },
            onDismiss = { enterAmount = false }
        )
    }
    description?.let { shown ->
        TicketDescriptionSheet(
            shown,
            onEdit = {
                description = null
                current?.let { onEdit(it.id, shown.ticketId) }
            },
            onDismiss = { description = null }
        )
    }
    if (showInfo && current != null) {
        CardInfoSheet(
            card = current,
            name = numberedName ?: current.name,
            previousUse = previousUse,
            onUseCountChange = viewModel::setUseCount,
            onDismiss = { showInfo = false }
        )
    }
    if (confirmDelete && current != null) {
        DeleteCardSheet(
            card = current,
            name = numberedName ?: current.name,
            title = stringResource(R.string.delete_title),
            useCount = uses.size,
            onDelete = {
                confirmDelete = false
                viewModel.delete(onDone = onBack)
            },
            onDismiss = { confirmDelete = false }
        )
    }
}

@Composable
private fun DetailContent(
    card: LoyaltyCard,
    name: String,
    landscapeFullscreen: Boolean,
    onBarcodeClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onShowDescription: () -> Unit = {}
) {
    Column(
        modifier = modifier.padding(horizontal = 24.dp, vertical = 8.dp),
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
                    .size(width = if (compact) 150.dp else 200.dp, height = if (compact) 80.dp else 110.dp)
                    .padding(12.dp)
            )
        }

        Text(
            name,
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )

        BarcodePanel(card, compact, onBarcodeClick)

        CardNumber(card.code, onShowDescription.takeIf { card.description != null })
        Text(
            // Sans plein écran en paysage, seul le toucher reste proposé.
            stringResource(if (landscapeFullscreen) R.string.fullscreen_hint else R.string.fullscreen_hint_tap),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 24.dp)
        )
    }
}

/** Code sur fond blanc ; le toucher l'affiche en plein écran. */
@Composable
fun BarcodePanel(card: LoyaltyCard, compact: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val bitmap by produceState<Bitmap?>(initialValue = null, card.code, card.format) {
        val rendered = withContext(Dispatchers.Default) { BarcodeRenderer.render(card.code, card.format) }
        value = rendered
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            shadowElevation = 4.dp,
            onClick = onClick,
            modifier = Modifier
                // Avec le panneau en dessous, un code carré ne doit pas prendre tout l'écran.
                .widthIn(max = if (compact && bitmap?.isSquare() == true) 260.dp else 420.dp)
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
    }
}

private fun Bitmap.isSquare(): Boolean = height > width / 2

/** Numéro de la carte, suivi d'un bouton discret pour le copier et précédé de l'icône de sa description éventuelle. */
@Composable
fun CardNumber(code: String, onShowDescription: (() -> Unit)? = null) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Même largeur que le bouton : le numéro reste centré sous le code.
        if (onShowDescription != null) {
            DescriptionButton(code, onShowDescription)
        } else {
            Spacer(Modifier.width(48.dp))
        }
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

/** « Aujourd'hui à 14:32 », « Hier à 14:32 », sinon la date et l'heure. */
private fun formatMoment(millis: Long, resources: Resources, locale: Locale): String {
    val moment = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    val format = { skeleton: String ->
        moment.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
    }
    val today = LocalDate.now()
    return when (moment.toLocalDate()) {
        today -> resources.getString(R.string.info_today_at, format("HHmm"))
        today.minusDays(1) -> resources.getString(R.string.info_yesterday_at, format("HHmm"))
        else -> format("dMMMMyyyyHHmm")
    }
}

@Composable
private fun CardInfoSheet(
    card: LoyaltyCard,
    name: String,
    previousUse: Long?,
    onUseCountChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    // Compteur avant sa remise à zéro : permet de l'annuler tant que la feuille est ouverte.
    var countBeforeReset by remember { mutableStateOf<Int?>(null) }
    val locale = LocalConfiguration.current.locales[0]
    val resources = LocalResources.current
    FidelySheet(
        title = name,
        subtitle = if (card.isTemporary) typeLabel(card) else stringResource(R.string.kind_loyalty),
        leading = { SheetLogo(card) },
        onDismiss = onDismiss
    ) {
        SheetPanel {
            InfoRow(
                R.drawable.ic_calendar,
                stringResource(R.string.info_added),
                formatDay(epochDayOf(card.createdAt), locale)
            )
            HorizontalDivider()
            InfoRow(
                R.drawable.ic_eye,
                stringResource(R.string.info_uses),
                resources.getQuantityString(R.plurals.info_uses_count, card.useCount, card.useCount)
            ) {
                val previousCount = countBeforeReset
                if (previousCount != null) {
                    TextButton(onClick = {
                        onUseCountChange(previousCount)
                        countBeforeReset = null
                    }) { Text(stringResource(R.string.undo)) }
                } else if (card.useCount > 0) {
                    TextButton(onClick = {
                        countBeforeReset = card.useCount
                        onUseCountChange(0)
                    }) { Text(stringResource(R.string.reset_uses)) }
                }
            }
            HorizontalDivider()
            InfoRow(
                R.drawable.ic_sort_recent,
                stringResource(R.string.info_previous),
                previousUse?.let { formatMoment(it, resources, locale) } ?: stringResource(R.string.info_first)
            )
            HorizontalDivider()
            InfoRow(R.drawable.ic_barcode, stringResource(R.string.info_format), barcodeFormatLabel(card.format))
        }
        SheetSecondaryButton(stringResource(R.string.close), onDismiss)
    }
}

@Composable
private fun InfoRow(@DrawableRes icon: Int, label: String, value: String, action: @Composable () -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.heightIn(min = 60.dp)
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
        action()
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
