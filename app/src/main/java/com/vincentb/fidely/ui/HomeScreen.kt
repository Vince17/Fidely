package com.vincentb.fidely.ui

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vincentb.fidely.CardsApp
import com.vincentb.fidely.R
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.data.comparatorFor
import com.vincentb.fidely.settings.AppSettings
import com.vincentb.fidely.settings.CardSort
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale

data class HomeUiState(
    /** Faux tant que la base n'a pas répondu : évite d'afficher « Aucune carte » au démarrage. */
    val loaded: Boolean = false,
    /** Nombre total de cartes, avant filtrage par la recherche. */
    val totalCount: Int = 0,
    val cards: List<LoyaltyCard> = emptyList(),
    val query: String = "",
    val settings: AppSettings = AppSettings()
)

class HomeViewModel(app: Application, private val savedState: SavedStateHandle) : AndroidViewModel(app) {

    private val settingsRepository = (app as CardsApp).settings
    private val query: StateFlow<String> = savedState.getStateFlow(KEY_QUERY, "")

    val state: StateFlow<HomeUiState> = combine(
        (app as CardsApp).repository.observeAll(),
        query,
        settingsRepository.settings
    ) { all, q, settings ->
        val needle = q.searchKey()
        HomeUiState(
            loaded = true,
            totalCount = all.size,
            cards = all
                .filter { needle.isEmpty() || it.name.searchKey().contains(needle) }
                .sortedWith(comparatorFor(settings.sort)),
            query = q,
            settings = settings
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun onQueryChange(value: String) {
        savedState[KEY_QUERY] = value
    }

    fun onSortChange(sort: CardSort) {
        settingsRepository.update { it.copy(sort = sort) }
    }

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    private val _messages = Channel<DataMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun import(uri: Uri) {
        if (_importing.value) return
        _importing.value = true
        viewModelScope.launch {
            try {
                _messages.send(importCsv(getApplication(), uri))
            } finally {
                _importing.value = false
            }
        }
    }

    private companion object {
        const val KEY_QUERY = "query"
    }
}

/** Texte normalisé pour la recherche : minuscules, sans accents, sans espaces superflus. */
private fun String.searchKey(): String = Normalizer.normalize(trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onAdd: () -> Unit,
    onOpen: (Long) -> Unit,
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

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbar.showSnackbar(it.text(resources)) }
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
                    onClick = onAdd,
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
                onAdd = onAdd,
                onImport = { importLauncher.launch(CSV_IMPORT_MIME_TYPES) },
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
            // En-tête qui défile avec la grille : recherche puis tri.
            item(span = { GridItemSpan(maxLineSpan) }, key = "search") {
                SearchField(
                    query = state.query,
                    onQueryChange = viewModel::onQueryChange,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "sort") {
                SortBar(
                    count = state.cards.size,
                    selected = settings.sort,
                    onSelect = viewModel::onSortChange
                )
            }

            if (state.cards.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                    Text(
                        stringResource(R.string.home_no_match, state.query.trim()),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp)
                    )
                }
            }

            items(state.cards, key = { it.id }) { card ->
                HomeCard(card, settings, onOpen = { onOpen(card.id) }, modifier = Modifier.animateItem())
            }
        }
    }
}

/** Carte de l'accueil : un appui l'ouvre, un appui long propose de copier son numéro. */
@Composable
private fun HomeCard(card: LoyaltyCard, settings: AppSettings, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        WalletCard(
            name = card.name,
            brandColor = rememberBrandColor(card, settings.logoBackground),
            showName = settings.showCardNames,
            onClick = onOpen,
            onLongClick = { menuOpen = true },
            onLongClickLabel = stringResource(R.string.card_options)
        ) { logoModifier -> LogoImage(card, logoModifier) }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.copy_number)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_copy), contentDescription = null) },
                onClick = {
                    copyCardCode(context, card.code)
                    menuOpen = false
                }
            )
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
