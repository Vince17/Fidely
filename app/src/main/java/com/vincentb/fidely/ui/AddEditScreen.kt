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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.vincentb.fidely.BuildConfig
import com.vincentb.fidely.R
import com.vincentb.fidely.barcode.BarcodeRenderer
import com.vincentb.fidely.logo.LogoChoice
import com.vincentb.fidely.logo.LogoKind
import com.vincentb.fidely.logo.LogoStore
import com.vincentb.fidely.scan.ScannerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

    when {
        state.code != null -> FormStep(state, viewModel, onBack = onClose)

        state.manualEntry -> ManualEntryStep(
            initialCode = state.previousCode.orEmpty(),
            initialFormat = state.previousCode?.let { state.previousFormat },
            onBack = onBackFromCodeStep,
            onConfirm = viewModel::onScanned,
            onScanInstead = viewModel::startScan
        )

        else -> Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.scan_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBackFromCodeStep) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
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
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
                OutlinedButton(
                    onClick = viewModel::startManualEntry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) { Text(stringResource(R.string.manual_entry_button)) }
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CodePreview(
                code = state.code.orEmpty(),
                format = state.format,
                onRescan = { viewModel.changeCode(manual = false) },
                onEnterManually = { viewModel.changeCode(manual = true) }
            )

            OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::onNameChange,
                label = { Text(stringResource(R.string.store_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { viewModel.save() })
            )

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
                onClick = viewModel::save,
                enabled = state.name.isNotBlank() && !state.saving,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(if (state.saving) R.string.saving else R.string.save)) }
        }
    }
}

@Composable
private fun CodePreview(code: String, format: String, onRescan: () -> Unit, onEnterManually: () -> Unit) {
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
