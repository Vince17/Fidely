package com.vincentb.fidely.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.vincentb.fidely.BuildConfig
import com.vincentb.fidely.R
import com.vincentb.fidely.barcode.BarcodeRenderer
import com.vincentb.fidely.data.BalanceUnit
import com.vincentb.fidely.data.CURRENCIES
import com.vincentb.fidely.data.TemporaryType
import com.vincentb.fidely.logo.LogoChoice
import com.vincentb.fidely.logo.LogoKind
import com.vincentb.fidely.logo.LogoStore
import com.vincentb.fidely.scan.ScannerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Currency
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditScreen(onClose: () -> Unit, viewModel: EditViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current

    LaunchedEffect(state.finished) {
        if (state.finished) {
            if (state.logoWarning) {
                Toast.makeText(
                    context,
                    resources.getString(R.string.toast_logo_failed),
                    Toast.LENGTH_LONG
                ).show()
            }
            onClose()
        }
    }

    // Édition : on attend le chargement de la carte avant d'afficher le formulaire.
    if (state.loading) {
        Scaffold {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(it)
            )
        }
        return
    }

    // Pendant un changement de code, « retour » revient au formulaire avec l'ancien code.
    val onBackFromCodeStep = { if (!viewModel.cancelCodeChange()) onClose() }
    BackHandler(enabled = state.code == null && state.previousCode != null) {
        viewModel.cancelCodeChange()
    }

    if (state.codeTarget != CodeTarget.CARD) {
        BackHandler(onBack = viewModel::closeCodeStep)
        TicketCodeStep(state, viewModel)
        return
    }
    state.ticketDraft?.let { ticket ->
        val back = { if (!viewModel.cancelTicket()) onClose() }
        BackHandler(onBack = back)
        val groups = state.tickets.mapNotNull { it.groupName }.distinct()
        TicketForm(ticket, state.type.ticketWords, groups, state.saving, viewModel, onBack = back)
        return
    }
    state.sameStore?.let { card ->
        SameStoreSheet(
            card = card,
            count = state.tickets.size.coerceAtLeast(1),
            logoBackground = viewModel.logoBackground,
            onAdd = viewModel::addToSameStore,
            onSeparate = { viewModel.save(separate = true) },
            onDismiss = viewModel::dismissSameStore
        )
    }

    when {
        state.code != null -> FormStep(state, viewModel, onBack = onClose)

        state.manualEntry -> ManualEntryStep(
            initialCode = state.previousCode.orEmpty(),
            initialFormat = state.previousCode?.let { state.previousFormat },
            onBack = onBackFromCodeStep,
            onConfirm = viewModel::onScanned,
            onScanInstead = viewModel::startScan
        )

        else -> ScanStep(state.readingImage, onBackFromCodeStep, viewModel)
    }
}

/** Scan ou saisie du code d'un billet : un nouveau, ou celui qui est en cours de modification. */
@Composable
private fun TicketCodeStep(state: EditUiState, viewModel: EditViewModel) {
    val draft = state.ticketDraft?.takeIf { state.codeTarget == CodeTarget.TICKET }
    when {
        state.manualEntry -> ManualEntryStep(
            initialCode = draft?.code.orEmpty(),
            initialFormat = draft?.format,
            onBack = viewModel::closeCodeStep,
            onConfirm = viewModel::onScanned,
            onScanInstead = viewModel::startScan
        )

        draft != null -> ScanStep(state.readingImage, viewModel::closeCodeStep, viewModel)

        else -> AddTicketsStep(state, viewModel)
    }
}

/** Scan d'un seul code. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScanStep(readingImage: Boolean, onBack: () -> Unit, viewModel: EditViewModel) {
    val snackbar = remember { SnackbarHostState() }
    var picking by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.scan_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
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
            ScannerView(
                onCode = viewModel::onScanned,
                paused = picking || readingImage,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                GalleryScanButton(
                    reading = readingImage,
                    viewModel = viewModel,
                    snackbar = snackbar,
                    onPicking = { picking = it },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = viewModel::startManualEntry, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.manual_entry_button))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormStep(state: EditUiState, viewModel: EditViewModel, onBack: () -> Unit) {
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) viewModel.selectLogo(LogoChoice.Local(uri)) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (state.isEditing) R.string.edit_card_title else R.string.new_card_title))
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                // Le montant est au milieu du formulaire : sans cela, le clavier le recouvrirait.
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!state.hasTickets) {
                CodePreview(
                    code = state.code.orEmpty(),
                    format = state.format,
                    onRescan = { viewModel.changeCode(manual = false) },
                    onEnterManually = { viewModel.changeCode(manual = true) }
                )
                KindSelector(temporary = state.temporary, onSelect = viewModel::setTemporary)
            }

            OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::onNameChange,
                label = {
                    Text(
                        stringResource(if (state.temporary) R.string.ticket_name_label else R.string.store_name_label)
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { viewModel.save() })
            )

            if (state.temporary) TemporaryFields(state, viewModel)

            Text(stringResource(R.string.logo_label), style = MaterialTheme.typography.titleMedium)
            if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())

            LogoPicker(
                state = state,
                onSelect = viewModel::selectLogo,
                onPickFromGallery = {
                    galleryLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            )

            if (BuildConfig.BRANDFETCH_CLIENT_ID.isBlank()) {
                // Pas de client ID Brandfetch : la recherche automatique de logos est désactivée.
                Text(
                    stringResource(R.string.logo_search_disabled),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else if (!state.searching && state.name.trim().length >= 2 && state.candidates.isEmpty()) {
                Text(
                    stringResource(R.string.logo_not_found),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = { viewModel.save() },
                enabled = state.name.isNotBlank() && !state.saving && !state.totalInvalid,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(if (state.saving) R.string.saving else R.string.save)) }
        }
    }
}

/** Carte de fidélité ou carte temporaire. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KindSelector(temporary: Boolean, onSelect: (Boolean) -> Unit) {
    val options = listOf(false to R.string.kind_loyalty, true to R.string.kind_temporary)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = temporary == value,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size)
            ) { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** Champs d'une carte temporaire : type, puis montant (ou nombre) et expiration, tous deux facultatifs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemporaryFields(state: EditUiState, viewModel: EditViewModel) {
    Column {
        Text(stringResource(R.string.type_label), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TemporaryType.entries.forEach { type ->
                FilterChip(
                    selected = type == state.type,
                    onClick = { viewModel.setType(type) },
                    label = { Text(stringResource(type.label)) }
                )
            }
        }
    }

    if (state.type == TemporaryType.OTHER) {
        OutlinedTextField(
            value = state.customType,
            onValueChange = viewModel::setCustomType,
            label = { Text(stringResource(R.string.custom_type_label)) },
            supportingText = { Text(stringResource(R.string.optional)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }

    val words = state.type.ticketWords
    if (!state.hasTickets || state.type.unit == BalanceUnit.AMOUNT) TotalField(state, viewModel)
    if (state.hasTickets) {
        TicketRows(state.tickets, words, onEdit = viewModel::editTicket, onRemove = viewModel::removeTicket)
    }
    if (state.canAddTickets) AddTicketsButton(words, viewModel::addTickets)

    ExpiryField(
        day = state.commonExpiry,
        onChange = viewModel::setExpiresOn,
        label = stringResource(if (state.hasTickets) words.expiryAll else R.string.expiry_label),
        hint = stringResource(if (state.mixedExpiry) words.expiryMixed else R.string.optional)
    )
    if (!state.hasTickets) DescriptionField(state.description, viewModel::setDescription)
}

/** Montant ou nombre d'utilisations, facultatif ; pour un carnet, montant d'un chèque, avec le total du carnet. */
@Composable
private fun TotalField(state: EditUiState, viewModel: EditViewModel) {
    val isAmount = state.type.unit == BalanceUnit.AMOUNT
    val bookletTotal = if (state.hasTickets) bookletText(state) else null
    OutlinedTextField(
        value = state.total,
        onValueChange = viewModel::setTotal,
        label = {
            Text(
                stringResource(
                    when (state.type.unit) {
                        BalanceUnit.AMOUNT -> if (state.hasTickets) R.string.voucher_amount else R.string.total_amount
                        BalanceUnit.ENTRIES -> R.string.total_entries
                        BalanceUnit.TRIPS -> R.string.total_trips
                        BalanceUnit.USES -> R.string.total_uses
                    }
                )
            )
        },
        singleLine = true,
        trailingIcon = if (isAmount) {
            { CurrencyPicker(state.currency, viewModel::setCurrency) }
        } else {
            null
        },
        isError = state.totalInvalid,
        supportingText = {
            Text(
                bookletTotal ?: stringResource(
                    when {
                        !state.totalInvalid -> R.string.optional
                        isAmount -> R.string.amount_invalid
                        else -> R.string.count_invalid
                    }
                )
            )
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (isAmount) KeyboardType.Decimal else KeyboardType.Number,
            imeAction = ImeAction.Done
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

/** Devise du montant, en bout de champ : son symbole, et la liste au toucher. */
@Composable
private fun CurrencyPicker(selected: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    val description = stringResource(R.string.currency_desc, Currency.getInstance(selected).getDisplayName(locale))
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = description }) {
            Text(currencySymbol(selected, locale), style = MaterialTheme.typography.titleMedium)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CURRENCIES.forEach { code ->
                DropdownMenuItem(
                    text = { Text(currencyName(code, locale)) },
                    trailingIcon = { Text(currencySymbol(code, locale)) },
                    onClick = {
                        onSelect(code)
                        open = false
                    }
                )
            }
        }
    }
}

private fun currencyName(code: String, locale: Locale): String =
    Currency.getInstance(code).getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }

/** Date choisie dans un calendrier ; la croix l'efface. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpiryField(
    day: Long?,
    onChange: (Long?) -> Unit,
    label: String = stringResource(R.string.expiry_label),
    hint: String = stringResource(R.string.optional)
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    Box {
        OutlinedTextField(
            value = day?.let { formatDay(it, locale) }.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            supportingText = { Text(hint) },
            singleLine = true,
            trailingIcon = { Icon(painterResource(R.drawable.ic_calendar), contentDescription = null) },
            modifier = Modifier
                .fillMaxWidth()
                // Remplacé par le bouton posé dessus, seul élément à annoncer.
                .clearAndSetSemantics {}
        )
        // Un champ en lecture seule garde les appuis pour lui : ce calque ouvre le calendrier.
        val value = day?.let { formatDay(it, locale) } ?: hint
        Box(
            Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(4.dp))
                .clickable(role = Role.Button) { picking = true }
                .semantics { contentDescription = "$label : $value" }
        )
        if (day != null) {
            IconButton(
                onClick = { onChange(null) },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 40.dp)
            ) { Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.expiry_clear)) }
        }
    }
    if (picking) {
        // Le calendrier Material compte en millisecondes UTC.
        val picker = rememberDatePickerState(initialSelectedDateMillis = day?.let { it * DAY_MS })
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    enabled = picker.selectedDateMillis != null,
                    onClick = {
                        onChange(picker.selectedDateMillis?.let { Math.floorDiv(it, DAY_MS) })
                        picking = false
                    }
                ) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { picking = false }) { Text(stringResource(R.string.cancel)) }
            }
        ) { DatePicker(picker) }
    }
}

private const val DAY_MS = 86_400_000L

@Composable
fun CodePreview(code: String, format: String, onRescan: () -> Unit, onEnterManually: () -> Unit) {
    val bitmap by produceState<Bitmap?>(initialValue = null, code, format) {
        val rendered = withContext(Dispatchers.Default) { BarcodeRenderer.render(code, format, 512) }
        value = rendered
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        bitmap?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = stringResource(R.string.scanned_code_desc),
                modifier = Modifier
                    .widthIn(max = 180.dp)
                    .fillMaxWidth()
                    .aspectRatio(bmp.width.toFloat() / bmp.height)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .padding(8.dp)
            )
        }
        Text(
            code,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            barcodeFormatLabel(format),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onRescan) { Text(stringResource(R.string.rescan)) }
            TextButton(onClick = onEnterManually) { Text(stringResource(R.string.edit_number)) }
        }
    }
}

@Composable
private fun LogoPicker(state: EditUiState, onSelect: (LogoChoice) -> Unit, onPickFromGallery: () -> Unit) {
    val context = LocalContext.current
    val local = state.logo as? LogoChoice.Local

    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            LogoOption(
                selected = state.logo == LogoChoice.None,
                title = stringResource(R.string.logo_none),
                onClick = { onSelect(LogoChoice.None) }
            ) {
                Text("Aa", style = MaterialTheme.typography.titleLarge, color = Color.Gray)
            }
        }
        item {
            LogoOption(
                selected = local != null,
                title = stringResource(R.string.logo_gallery),
                onClick = onPickFromGallery
            ) {
                if (local != null) {
                    AsyncImage(
                        model = local.uri,
                        contentDescription = stringResource(R.string.logo_chosen_image),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                    )
                } else {
                    Text("＋", style = MaterialTheme.typography.headlineMedium, color = Color.Gray)
                }
            }
        }
        state.existingLogoFile?.let { file ->
            item {
                LogoOption(
                    selected = state.logo == LogoChoice.Keep,
                    title = stringResource(R.string.logo_current),
                    onClick = { onSelect(LogoChoice.Keep) }
                ) {
                    AsyncImage(
                        model = LogoStore.file(context, file),
                        contentDescription = stringResource(R.string.logo_current_desc),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                    )
                }
            }
        }
        items(state.candidates, key = { it.imageUrl }) { candidate ->
            LogoOption(
                selected = (state.logo as? LogoChoice.Remote)?.url == candidate.imageUrl,
                title = candidate.title,
                subtitle = stringResource(
                    if (candidate.kind == LogoKind.ICON) R.string.logo_kind_icon else R.string.logo_kind_logo,
                    candidate.subtitle.orEmpty()
                ),
                onClick = { onSelect(LogoChoice.Remote(candidate.imageUrl)) }
            ) {
                AsyncImage(
                    model = candidate.imageUrl,
                    contentDescription = candidate.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                )
            }
        }
    }
}

@Composable
private fun LogoOption(
    selected: Boolean,
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    content: @Composable () -> Unit
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier = Modifier.width(96.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(96.dp, 72.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White)
                .border(if (selected) 3.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) { content() }
        Spacer(Modifier.height(4.dp))
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
