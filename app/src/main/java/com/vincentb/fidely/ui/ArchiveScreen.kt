package com.vincentb.fidely.ui

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vincentb.fidely.CardsApp
import com.vincentb.fidely.R
import com.vincentb.fidely.data.ArchiveReason
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.data.archiveReason
import com.vincentb.fidely.data.daysBeforeDeletion
import com.vincentb.fidely.data.epochDayOf
import com.vincentb.fidely.data.isArchived
import com.vincentb.fidely.data.numberedNames
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ArchiveViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = (app as CardsApp).repository
    val settings = (app as CardsApp).settings.settings

    /** Cartes archivées par raison, les plus récemment archivées d'abord ; null tant que la base n'a pas répondu. */
    val cards: StateFlow<Map<ArchiveReason, List<LoyaltyCard>>?> = repository.observeAll()
        .map { all ->
            all.filter { it.isArchived }
                .sortedByDescending { it.archivedAt }
                .groupBy { it.archiveReason() }
                .toSortedMap()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val numberedNames: StateFlow<Map<Long, String>> = repository.observeAll()
        .map { it.numberedNames() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _messages = Channel<Int>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun restore(card: LoyaltyCard) {
        viewModelScope.launch {
            val undone = repository.restore(card.id)
            _messages.send(if (undone) R.string.restored_use_undone else R.string.restored)
        }
    }

    fun delete(card: LoyaltyCard) {
        viewModelScope.launch {
            repository.delete(card)
            _messages.send(R.string.deleted_forever)
        }
    }
}

@get:StringRes
private val ArchiveReason.title: Int
    get() = when (this) {
        ArchiveReason.USED -> R.string.archive_used
        ArchiveReason.EXPIRED -> R.string.archive_expired
        ArchiveReason.MANUAL -> R.string.archive_manual
    }

/** Cartes temporaires utilisées, expirées ou rangées à la main : à restaurer ou à supprimer définitivement. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: ArchiveViewModel = viewModel()) {
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    val names by viewModel.numberedNames.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    var deletingId by rememberSaveable { mutableStateOf<Long?>(null) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbar.showSnackbar(resources.getString(it)) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.archived)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        val groups = cards ?: return@Scaffold
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            item(key = "hint") {
                Text(
                    stringResource(if (groups.isEmpty()) R.string.archive_empty else R.string.archive_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            groups.forEach { (reason, group) ->
                item(key = reason.name) {
                    Text(
                        stringResource(reason.title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(group, key = { it.id }) { card ->
                    val expiredOn = card.expiresOn?.takeIf { reason == ArchiveReason.EXPIRED }
                    val status = if (expiredOn != null) {
                        stringResource(R.string.expired_on, formatDay(expiredOn, locale))
                    } else {
                        stringResource(R.string.archived_on, formatDay(epochDayOf(card.archivedAt ?: 0), locale))
                    }
                    val daysLeft = settings.archiveRetention?.let { card.daysBeforeDeletion(it) }
                    val deletion = daysLeft?.toInt()?.let {
                        if (it > 0) {
                            pluralStringResource(R.plurals.deleted_in, it, it)
                        } else {
                            stringResource(R.string.deleted_today)
                        }
                    }
                    TicketCard(
                        card = card,
                        name = names[card.id] ?: card.name,
                        brandColor = rememberBrandColor(card, settings.logoBackground),
                        onClick = { onOpen(card.id) },
                        status = listOfNotNull(status, deletion).joinToString("\n"),
                        modifier = Modifier.animateItem(),
                        trailing = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                TextButton(onClick = { viewModel.restore(card) }) {
                                    Text(stringResource(R.string.restore))
                                }
                                IconButton(onClick = { deletingId = card.id }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.delete_forever),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    cards?.values?.flatten()?.firstOrNull { it.id == deletingId }?.let { card ->
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text(stringResource(R.string.delete_forever_title)) },
            text = { Text(stringResource(R.string.delete_forever_message, names[card.id] ?: card.name)) },
            confirmButton = {
                TextButton(onClick = {
                    deletingId = null
                    viewModel.delete(card)
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deletingId = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}
