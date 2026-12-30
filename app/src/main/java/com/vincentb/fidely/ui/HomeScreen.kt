package com.vincentb.fidely.ui

import android.app.Application
import android.content.res.Resources
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vincentb.fidely.CardsApp
import com.vincentb.fidely.R
import com.vincentb.fidely.data.BY_EXPIRY
import com.vincentb.fidely.data.CardRepository
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.data.TemporaryType
import com.vincentb.fidely.data.canGroupWith
import com.vincentb.fidely.data.comparatorFor
import com.vincentb.fidely.data.hasTickets
import com.vincentb.fidely.data.isArchived
import com.vincentb.fidely.data.isGroupable
import com.vincentb.fidely.data.isTemporary
import com.vincentb.fidely.data.numberedNames
import com.vincentb.fidely.settings.AppSettings
import com.vincentb.fidely.settings.CardSort
import com.vincentb.fidely.settings.HomeTab
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale

/** Filtre de l'onglet « Temporaires » : un type, ou un type saisi librement ([custom]). */
data class TypeFilter(val type: TemporaryType, val custom: String?) {
    /** Identifiant, insensible à la casse et aux accents pour regrouper les saisies voisines. */
    val key: String get() = "${type.name}/${custom.orEmpty().searchKey()}"
}

private fun LoyaltyCard.isIn(tab: HomeTab): Boolean = when (tab) {
    HomeTab.ALL -> true
    HomeTab.LOYALTY -> !isTemporary
    HomeTab.TEMPORARY -> isTemporary
}

private val LoyaltyCard.typeFilter: TypeFilter? get() = type?.let { TypeFilter(it, customType) }

data class HomeUiState(
    /** Faux tant que la base n'a pas répondu : évite d'afficher « Aucune carte » au démarrage. */
    val loaded: Boolean = false,
    /** Nombre total de cartes, avant filtrage par la recherche. */
    val totalCount: Int = 0,
    val cards: List<LoyaltyCard> = emptyList(),
    val query: String = "",
    /** Les onglets n'apparaissent qu'avec une première carte temporaire (même archivée). */
    val hasTemporary: Boolean = false,
    val tab: HomeTab = HomeTab.ALL,
    /** Types présents parmi les cartes temporaires actives, pour les filtres. */
    val types: List<TypeFilter> = emptyList(),
    val typeFilter: TypeFilter? = null,
    /** Noms numérotés des cartes homonymes, par identifiant. */
    val numberedNames: Map<Long, String> = emptyMap(),
    val archivedCount: Int = 0,
    /** Cartes temporaires actives que l'on peut regrouper, sans tenir compte des filtres. */
    val groupable: List<LoyaltyCard> = emptyList(),
    val settings: AppSettings = AppSettings()
) {
    /** Les résultats d'une recherche forment une seule liste ; sinon les cartes épinglées ont leur section. */
    val searching: Boolean get() = query.isNotBlank()
    val showSections: Boolean get() = !searching && cards.any { it.pinned }

    fun groupableWith(card: LoyaltyCard): List<LoyaltyCard> =
        groupable.filter { it.id != card.id && it.canGroupWith(card) }
}

class HomeViewModel(app: Application, private val savedState: SavedStateHandle) : AndroidViewModel(app) {

    private val settingsRepository = (app as CardsApp).settings
    private val query: StateFlow<String> = savedState.getStateFlow(KEY_QUERY, "")

    val state: StateFlow<HomeUiState> = combine(
        (app as CardsApp).repository.observeAll(),
        query,
        // Null tant qu'aucun onglet n'a été touché : l'onglet choisi dans les paramètres s'applique.
        savedState.getStateFlow<String?>(KEY_TAB, null),
        savedState.getStateFlow<String?>(KEY_TYPE, null),
        settingsRepository.settings
    ) { all, q, tabName, typeName, settings ->
        val needle = q.searchKey()
        val hasTemporary = all.any { it.isTemporary }
        val active = all.filterNot { it.isArchived }
        val tab = when {
            !hasTemporary -> HomeTab.ALL

            tabName != null -> HomeTab.valueOf(tabName)

            // Sans carte à y montrer, l'onglet des paramètres ouvrirait l'application sur une liste vide.
            active.any { it.isIn(settings.homeTab) } -> settings.homeTab

            else -> HomeTab.ALL
        }
        val names = all.numberedNames()
        val types = active.mapNotNull { it.typeFilter }
            .distinctBy { it.key }
            .sortedWith(compareBy({ it.type }, { it.key }))
        // Un filtre dont la dernière carte a disparu ne doit pas laisser une liste vide.
        val typeFilter = types.firstOrNull { it.key == typeName }
        val order = if (tab == HomeTab.TEMPORARY) BY_EXPIRY else comparatorFor(settings.sort)
        HomeUiState(
            loaded = true,
            totalCount = all.size,
            cards = active
                .filter { it.isIn(tab) }
                .filter { tab != HomeTab.TEMPORARY || typeFilter == null || it.typeFilter?.key == typeFilter.key }
                .filter { needle.isEmpty() || (names[it.id] ?: it.name).searchKey().contains(needle) }
                // Épinglées d'abord, ici et non dans comparatorFor() : le widget garde son ordre.
                .sortedWith(compareByDescending<LoyaltyCard> { it.pinned }.then(order)),
            query = q,
            hasTemporary = hasTemporary,
            tab = tab,
            types = types,
            typeFilter = typeFilter,
            numberedNames = names,
            archivedCount = all.size - active.size,
            groupable = active.filter { it.isGroupable },
            settings = settings
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        // Un nouveau choix dans les paramètres prend effet tout de suite, même si un onglet avait été touché.
        viewModelScope.launch {
            settingsRepository.settings.map { it.homeTab }.distinctUntilChanged().drop(1)
                .collect { savedState[KEY_TAB] = null }
        }
    }

    fun onQueryChange(value: String) {
        savedState[KEY_QUERY] = value
    }

    fun onTabChange(tab: HomeTab) {
        savedState[KEY_TAB] = tab.name
    }

    fun onTypeFilterChange(filter: TypeFilter?) {
        savedState[KEY_TYPE] = filter?.key
    }

    /** Archive les cartes expirées, puis supprime celles qui sont archivées depuis trop longtemps. */
    fun tidyCards() {
        viewModelScope.launch {
            val repository = (getApplication<Application>() as CardsApp).repository
            repository.archiveExpired()
            settingsRepository.settings.value.archiveRetention?.let { repository.deleteOverdue(it) }
        }
    }

    fun onSortChange(sort: CardSort) {
        settingsRepository.update { it.copy(sort = sort) }
    }

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    /** Message à afficher, avec l'action qui l'annule ; [onDone] est appelé si elle n'a pas été demandée. */
    class Message(val undo: (() -> Unit)? = null, val onDone: () -> Unit = {}, val text: (Resources) -> String)

    private val _messages = Channel<Message>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun import(uri: Uri) {
        if (_importing.value) return
        _importing.value = true
        viewModelScope.launch {
            try {
                val result = importCards(getApplication(), uri)
                _messages.send(Message { result.text(it) })
            } finally {
                _importing.value = false
            }
        }
    }

    fun togglePin(card: LoyaltyCard) {
        viewModelScope.launch {
            (getApplication<Application>() as CardsApp).repository.setPinned(card.id, !card.pinned)
            _messages.send(
                Message { it.getString(if (card.pinned) R.string.card_unpinned else R.string.card_pinned) }
            )
        }
    }

    /** Range les billets des cartes [others] dans la carte [cardId]. */
    fun group(cardId: Long, others: Set<Long>) {
        val repository: CardRepository = (getApplication<Application>() as CardsApp).repository
        viewModelScope.launch {
            val grouping = repository.group(cardId, others) ?: return@launch
            _messages.send(
                Message(
                    undo = { viewModelScope.launch { repository.undoGrouping(grouping) } },
                    onDone = { repository.forgetGrouping(grouping) }
                ) { it.getString(R.string.grouped) }
            )
        }
    }

    private companion object {
        const val KEY_QUERY = "query"
        const val KEY_TAB = "tab"
        const val KEY_TYPE = "type"
    }
}

/** Texte normalisé pour la recherche : minuscules, sans accents, sans espaces superflus. */
private fun String.searchKey(): String = Normalizer.normalize(trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onAdd: (temporary: Boolean) -> Unit,
    onOpen: (Long) -> Unit,
    onArchive: () -> Unit,
    onSettings: () -> Unit,
    viewModel: HomeViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings = state.settings
    // Barre compacte (pas d'espace perdu) qui se teinte légèrement quand la liste défile dessous.
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val gridState = rememberLazyGridState()
    // Le bouton « Ajouter » se réduit à une icône dès qu'on fait défiler la liste.
    val fabExpanded by remember { derivedStateOf { gridState.firstVisibleItemIndex == 0 } }
    val importing by viewModel.importing.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.import(uri) }

    // À chaque retour sur l'accueil : l'application peut rester ouverte plusieurs jours.
    LifecycleResumeEffect(Unit) {
        viewModel.tidyCards()
        onPauseOrDispose {}
    }

    LaunchedEffect(Unit) {
        // Le dernier message remplace le précédent, sans file d'attente.
        viewModel.messages.collectLatest { message ->
            var undone = false
            try {
                val result = snackbar.showSnackbar(
                    message = message.text(resources),
                    actionLabel = message.undo?.let { resources.getString(R.string.undo) },
                    duration = if (message.undo != null) SnackbarDuration.Long else SnackbarDuration.Short
                )
                undone = result == SnackbarResult.ActionPerformed
                if (undone) message.undo?.invoke()
            } finally {
                // Y compris quand un autre message ou un autre écran l'interrompt.
                if (!undone) message.onDone()
            }
        }
    }

    var groupingId by rememberSaveable { mutableStateOf<Long?>(null) }
    state.groupable.firstOrNull { it.id == groupingId }?.let { card ->
        GroupCardsSheet(
            card = card,
            candidates = state.groupableWith(card),
            names = state.numberedNames,
            onGroup = { others ->
                groupingId = null
                viewModel.group(card.id, others)
            },
            onDismiss = { groupingId = null }
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                // Logo + nom de l'application à gauche, paramètres alignés à droite.
                title = { FidelyBrand() },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings))
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            // Sans carte, les boutons sont au centre de l'écran : pas de bouton flottant en doublon.
            if (state.totalCount > 0) {
                ExtendedFloatingActionButton(
                    onClick = { onAdd(state.tab == HomeTab.TEMPORARY) },
                    expanded = fabExpanded,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.add_card)) },
                    shape = MaterialTheme.shapes.large
                )
            }
        }
    ) { padding ->
        if (!state.loaded) return@Scaffold
        if (state.totalCount == 0) {
            EmptyHome(
                importing = importing,
                onAdd = { onAdd(false) },
                onImport = { importLauncher.launch(IMPORT_MIME_TYPES) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            )
            return@Scaffold
        }

        LazyVerticalGrid(
            state = gridState,
            columns = if (settings.columns > 0) {
                GridCells.Fixed(settings.columns)
            } else {
                GridCells.Adaptive(minSize = 160.dp)
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // En-tête qui défile avec la grille : recherche, onglets, puis tri ou filtres.
            item(span = { GridItemSpan(maxLineSpan) }, key = "search") {
                SearchField(
                    query = state.query,
                    onQueryChange = viewModel::onQueryChange,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (state.hasTemporary) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "tabs") {
                    HomeTabs(selected = state.tab, onSelect = viewModel::onTabChange)
                }
            }
            if (state.tab != HomeTab.TEMPORARY) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "sort") {
                    SortBar(
                        count = state.cards.size,
                        selected = settings.sort,
                        onSelect = viewModel::onSortChange
                    )
                }
            } else if (state.types.size > 1) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "types") {
                    TypeFilters(state.types, state.typeFilter, viewModel::onTypeFilterChange)
                }
            }

            if (state.cards.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                    Text(
                        if (state.query.isBlank()) {
                            stringResource(R.string.home_empty_title)
                        } else {
                            stringResource(R.string.home_no_match, state.query.trim())
                        },
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp)
                    )
                }
            }

            val asTickets = state.tab == HomeTab.TEMPORARY
            val cardItems = { cards: List<LoyaltyCard> ->
                items(
                    cards,
                    key = { it.id },
                    span = if (asTickets) {
                        { GridItemSpan(maxLineSpan) }
                    } else {
                        null
                    }
                ) { card ->
                    HomeCard(
                        card = card,
                        name = state.numberedNames[card.id] ?: card.name,
                        settings = settings,
                        asTicket = asTickets,
                        showPin = state.searching && card.pinned,
                        onOpen = { onOpen(card.id) },
                        onTogglePin = { viewModel.togglePin(card) },
                        // Il faut au moins une autre carte à regrouper.
                        onGroup = { groupingId = card.id }.takeIf { state.groupableWith(card).isNotEmpty() },
                        modifier = Modifier.animateItem()
                    )
                }
            }
            if (state.showSections) {
                val (pinned, others) = state.cards.partition { it.pinned }
                item(span = { GridItemSpan(maxLineSpan) }, key = "pinned") {
                    SectionTitle(stringResource(R.string.section_pinned), pinned = true, Modifier.animateItem())
                }
                cardItems(pinned)
                if (others.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "others") {
                        SectionTitle(stringResource(R.string.section_others), pinned = false, Modifier.animateItem())
                    }
                    cardItems(others)
                }
            } else {
                cardItems(state.cards)
            }

            if (asTickets && state.archivedCount > 0) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "archive") {
                    ArchiveRow(state.archivedCount, onClick = onArchive)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTabs(selected: HomeTab, onSelect: (HomeTab) -> Unit) {
    PrimaryTabRow(selectedTabIndex = selected.ordinal, containerColor = Color.Transparent) {
        HomeTab.entries.forEach { tab ->
            Tab(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                text = { Text(stringResource(tab.label), maxLines = 1) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Filtres par type de carte temporaire, sur une ligne qui défile. */
@Composable
private fun TypeFilters(types: List<TypeFilter>, selected: TypeFilter?, onSelect: (TypeFilter?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(listOf(null) + types) { filter ->
            FilterChip(
                selected = filter?.key == selected?.key,
                onClick = { onSelect(filter) },
                label = { Text(filter?.custom ?: stringResource(filter?.type?.label ?: R.string.type_all)) }
            )
        }
    }
}

/** Titre d'une section de l'accueil, précédé d'une épingle pour les cartes épinglées. */
@Composable
private fun SectionTitle(text: String, pinned: Boolean, modifier: Modifier = Modifier) {
    val color = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 4.dp)
            .semantics { heading() }
    ) {
        if (pinned) {
            Icon(
                painterResource(R.drawable.ic_pin_filled),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** Accès aux cartes archivées, en bas de l'onglet « Temporaires ». */
@Composable
private fun ArchiveRow(count: Int, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 14.dp)
    ) {
        Icon(
            painterResource(R.drawable.ic_archive),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Text(stringResource(R.string.archived), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(
            count.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Carte de l'accueil : un appui l'ouvre, un appui long propose de l'épingler, de copier son numéro ou de la regrouper. */
@Composable
private fun HomeCard(
    card: LoyaltyCard,
    name: String,
    settings: AppSettings,
    asTicket: Boolean,
    showPin: Boolean,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit,
    onGroup: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        val brandColor = rememberBrandColor(card, settings.logoBackground)
        val optionsLabel = stringResource(R.string.card_options)
        if (asTicket) {
            TicketCard(
                card = card,
                name = name,
                brandColor = brandColor,
                onClick = onOpen,
                onLongClick = { menuOpen = true },
                onLongClickLabel = optionsLabel,
                pinned = showPin
            )
        } else {
            WalletCard(
                name = name,
                brandColor = brandColor,
                showName = settings.showCardNames,
                onClick = onOpen,
                onLongClick = { menuOpen = true },
                onLongClickLabel = optionsLabel,
                ticket = card.isTemporary,
                info = tileInfo(card),
                pinned = showPin
            ) { logoModifier -> LogoImage(card, logoModifier) }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(if (card.pinned) R.string.unpin else R.string.pin)) },
                leadingIcon = { Icon(painterResource(pinIcon(card.pinned)), contentDescription = null) },
                onClick = {
                    onTogglePin()
                    menuOpen = false
                }
            )
            // Avec plusieurs billets, chaque numéro se copie depuis la carte ouverte.
            if (!card.hasTickets) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.copy_number)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_copy), contentDescription = null) },
                    onClick = {
                        copyCardCode(context, card.code)
                        menuOpen = false
                    }
                )
            }
            if (onGroup != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.group_with)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_group), contentDescription = null) },
                    onClick = {
                        onGroup()
                        menuOpen = false
                    }
                )
            }
        }
    }
}

/** Accueil sans carte : « Aucune carte » en grand, puis « Ajouter une carte » et « Importer ». */
@Composable
private fun EmptyHome(importing: Boolean, onAdd: () -> Unit, onImport: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.ic_fidely_logo),
                contentDescription = null,
                modifier = Modifier.size(96.dp)
            )
            Box(Modifier.height(24.dp))
            Text(
                stringResource(R.string.home_empty_title),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.SemiBold
            )
            Box(Modifier.height(32.dp))
            Button(
                onClick = onAdd,
                enabled = !importing,
                shape = MaterialTheme.shapes.large,
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = Modifier.widthIn(min = 240.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Box(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.add_card))
            }
            Box(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onImport,
                enabled = !importing,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.widthIn(min = 240.dp)
            ) {
                if (importing) {
                    CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), strokeWidth = 2.dp)
                    Box(Modifier.size(ButtonDefaults.IconSpacing))
                }
                Text(stringResource(R.string.home_import))
            }
        }
    }
}

/** Barre de recherche Material 3 : pleine largeur, très arrondie, fond tonal, sans soulignement. */
@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val focusManager = LocalFocusManager.current
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.search_placeholder)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.search_clear))
                }
            }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        modifier = modifier
    )
}

/** Ligne discrète : nombre de cartes à gauche, icône de tri à droite (menu déroulant). */
@Composable
private fun SortBar(count: Int, selected: CardSort, onSelect: (CardSort) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    val resources = LocalResources.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            resources.getQuantityString(R.plurals.card_count, count, count),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp)
        )
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    painterResource(R.drawable.ic_sort),
                    contentDescription = stringResource(R.string.sort_by, stringResource(selected.label)),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                CardSort.entries.forEach { sort ->
                    DropdownMenuItem(
                        text = { Text(stringResource(sort.label)) },
                        leadingIcon = { Icon(painterResource(sort.icon), contentDescription = null) },
                        trailingIcon = if (sort == selected) {
                            { Icon(Icons.Default.Check, contentDescription = stringResource(R.string.sort_selected)) }
                        } else {
                            null
                        },
                        onClick = {
                            onSelect(sort)
                            menuOpen = false
                        }
                    )
                }
            }
        }
    }
}
