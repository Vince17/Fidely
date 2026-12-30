package com.vincentb.fidely.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.vincentb.fidely.R
import com.vincentb.fidely.barcode.BarcodeRenderer
import com.vincentb.fidely.data.BalanceUnit
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.data.Ticket
import com.vincentb.fidely.scan.ScannerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Nom du billet : celui saisi, sinon « Billet 2 » ou « Chèque 2 » d'après son rang. */
@Composable
fun ticketName(ticket: Ticket, words: TicketWords): String =
    ticket.label ?: stringResource(words.defaultName, ticket.position + 1)

/** « 11 chèques, soit 110,00 € au total » ; null si l'on n'a pas encore le montant d'un chèque. */
@Composable
fun bookletText(state: EditUiState): String? {
    val value = state.totalValue?.takeIf { state.type.unit == BalanceUnit.AMOUNT } ?: return null
    val count = state.tickets.size.coerceAtLeast(1)
    return stringResource(
        R.string.vouchers_total,
        LocalResources.current.getQuantityString(R.plurals.count_vouchers, count, count),
        formatAmount(value * count, state.currency, LocalConfiguration.current.locales[0])
    )
}

/** Billets de la carte dans le formulaire : toucher une ligne pour la modifier, la croix pour la retirer. */
@Composable
fun TicketRows(tickets: List<Ticket>, words: TicketWords, onEdit: (Int) -> Unit, onRemove: (Int) -> Unit) {
    Column {
        Text(
            stringResource(words.title, tickets.size),
            style = MaterialTheme.typography.titleMedium
        )
        tickets.forEachIndexed { index, ticket ->
            val name = ticketName(ticket, words)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        onClickLabel = stringResource(R.string.edit_ticket_title, name),
                        onClick = { onEdit(index) }
                    )
                    .padding(vertical = 8.dp)
            ) {
                CodeThumbnail(ticket)
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleSmall)
                    CardCode(ticket.code, MaterialTheme.typography.bodySmall)
                    ticket.groupName?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { onRemove(index) }) {
                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.ticket_remove, name))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun CodeThumbnail(ticket: Ticket) {
    val bitmap by produceState<Bitmap?>(initialValue = null, ticket.code, ticket.format) {
        val rendered = withContext(Dispatchers.Default) { BarcodeRenderer.render(ticket.code, ticket.format, 192) }
        value = rendered
    }
    Box(
        Modifier
            .size(56.dp, 40.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White)
            .padding(4.dp)
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Détails libres d'un billet : place, heure, porte… */
@Composable
fun DescriptionField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.description_label)) },
        placeholder = { Text(stringResource(R.string.description_hint)) },
        supportingText = { Text(stringResource(R.string.optional)) },
        minLines = 3,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth()
    )
}

/** Un billet de la carte : code, nom, groupe, description et expiration. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TicketForm(
    ticket: Ticket,
    words: TicketWords,
    groups: List<String>,
    saving: Boolean,
    viewModel: EditViewModel,
    onBack: () -> Unit
) {
    val defaultName = stringResource(words.defaultName, ticket.position + 1)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.edit_ticket_title, ticketName(ticket, words))) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            CodePreview(
                code = ticket.code,
                format = ticket.format,
                onRescan = { viewModel.changeTicketCode(manual = false) },
                onEnterManually = { viewModel.changeTicketCode(manual = true) }
            )
            OutlinedTextField(
                value = ticket.label.orEmpty(),
                onValueChange = { value -> viewModel.updateTicket { it.copy(label = value.ifEmpty { null }) } },
                label = { Text(stringResource(words.label)) },
                placeholder = { Text(defaultName) },
                supportingText = { Text(stringResource(R.string.optional)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Column {
                OutlinedTextField(
                    value = ticket.groupName.orEmpty(),
                    onValueChange = { value -> viewModel.updateTicket { it.copy(groupName = value.ifEmpty { null }) } },
                    label = { Text(stringResource(R.string.group_label)) },
                    supportingText = { Text(stringResource(words.groupHint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    groups.forEach { group ->
                        val selected = ticket.groupName?.trim() == group
                        FilterChip(
                            selected = selected,
                            onClick = {
                                viewModel.updateTicket { it.copy(groupName = if (selected) null else group) }
                            },
                            label = { Text(group) }
                        )
                    }
                }
            }
            DescriptionField(ticket.description.orEmpty()) { value ->
                viewModel.updateTicket { it.copy(description = value.ifEmpty { null }) }
            }
            ExpiryField(ticket.expiresOn, { day -> viewModel.updateTicket { it.copy(expiresOn = day) } })
            Button(onClick = viewModel::saveTicket, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.save))
            }
        }
    }
}

/** Scan de billets à la suite : l'appareil photo reste ouvert jusqu'à « Terminer ». */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddTicketsStep(state: EditUiState, viewModel: EditViewModel) {
    val resources = LocalResources.current
    val haptics = LocalHapticFeedback.current
    val scan = state.lastScan
    val words = state.type.ticketWords
    val snackbar = remember { SnackbarHostState() }
    var picking by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(scan) {
        if (scan != null) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(words.scanTitle)) },
                navigationIcon = {
                    IconButton(onClick = viewModel::closeCodeStep) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                ScannerView(
                    onCode = viewModel::onScanned,
                    continuous = true,
                    paused = picking || state.readingImage,
                    modifier = Modifier.fillMaxSize()
                )
                if (scan != null) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.inverseSurface,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(16.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite }
                    ) {
                        Text(
                            stringResource(
                                if (scan.added) words.added else words.known,
                                scan.number
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                val count = state.tickets.size.coerceAtLeast(1)
                Text(
                    bookletText(state) ?: resources.getQuantityString(words.count, count, count),
                    style = MaterialTheme.typography.titleMedium
                )
                GalleryScanButton(
                    reading = state.readingImage,
                    viewModel = viewModel,
                    snackbar = snackbar,
                    onPicking = { picking = it },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = viewModel::startManualEntry, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.manual_entry_button))
                }
                Button(onClick = viewModel::closeCodeStep, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.done))
                }
            }
        }
    }
}

/** Une carte de la même enseigne existe déjà : y ranger les nouveaux billets, ou créer une autre carte. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SameStoreSheet(
    card: LoyaltyCard,
    count: Int,
    logoBackground: Boolean,
    onAdd: () -> Unit,
    onSeparate: () -> Unit,
    onDismiss: () -> Unit
) {
    val resources = LocalResources.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
        ) {
            Text(stringResource(R.string.same_store_title, card.name), style = MaterialTheme.typography.titleLarge)
            Text(
                resources.getQuantityString(card.type.ticketWords.sameStoreMessage, count, count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TicketCard(
                card = card,
                name = card.name,
                brandColor = rememberBrandColor(card, logoBackground),
                onClick = onAdd
            )
            val buttonModifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
            Button(onClick = onAdd, modifier = buttonModifier) { Text(stringResource(R.string.same_store_add)) }
            OutlinedButton(onClick = onSeparate, modifier = buttonModifier) {
                Text(stringResource(R.string.same_store_separate))
            }
        }
    }
}

/** Bouton d'ajout de billets, sous le code ou sous la liste des billets. */
@Composable
fun AddTicketsButton(words: TicketWords, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Icon(painterResource(R.drawable.ic_ticket), contentDescription = null, modifier = Modifier.size(20.dp))
        Text(stringResource(words.add), Modifier.padding(start = 8.dp))
    }
}
