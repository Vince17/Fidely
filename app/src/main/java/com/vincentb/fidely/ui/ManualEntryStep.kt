package com.vincentb.fidely.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vincentb.fidely.R
import com.vincentb.fidely.barcode.BarcodeRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Valeur spéciale du sélecteur : le format est deviné à partir du numéro. */
private const val AUTO_FORMAT = "AUTO"

/** Formats proposés à la saisie manuelle (noms ZXing) et leur libellé (traduit pour AUTO et QR_CODE). */
private val MANUAL_FORMATS = listOf(
    AUTO_FORMAT to "Automatique",
    "CODE_128" to "Code 128",
    "EAN_13" to "EAN-13",
    "EAN_8" to "EAN-8",
    "UPC_A" to "UPC-A",
    "UPC_E" to "UPC-E",
    "CODE_39" to "Code 39",
    "CODE_93" to "Code 93",
    "CODABAR" to "Codabar",
    "ITF" to "ITF",
    "QR_CODE" to "QR code",
    "DATA_MATRIX" to "Data Matrix",
    "PDF_417" to "PDF417",
    "AZTEC" to "Aztec",
)

/** Formats qui n'acceptent que des chiffres : clavier numérique. */
private val NUMERIC_FORMATS = setOf("EAN_13", "EAN_8", "UPC_A", "UPC_E", "ITF")

@Composable
fun barcodeFormatLabel(format: String): String = when (format) {
    AUTO_FORMAT -> stringResource(R.string.format_auto)
    "QR_CODE" -> stringResource(R.string.format_qr)
    else -> MANUAL_FORMATS.firstOrNull { it.first == format }?.second ?: format
}

/** Retire espaces et tirets d'un numéro uniquement composé de chiffres (ex. « 1234 5678 »). */
private fun normalize(input: String): String {
    val trimmed = input.trim()
    val compact = trimmed.filterNot { it == ' ' || it == '-' }
    return if (compact.isNotEmpty() && compact.all { it.isDigit() }) compact else trimmed
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualEntryStep(
    initialCode: String,
    initialFormat: String?,
    onBack: () -> Unit,
    onConfirm: (code: String, format: String) -> Unit,
    onScanInstead: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(initialCode) }
    var selected by rememberSaveable { mutableStateOf(initialFormat ?: AUTO_FORMAT) }
    var menuOpen by remember { mutableStateOf(false) }

    val code = normalize(text)
    val format = if (selected == AUTO_FORMAT) BarcodeRenderer.guessFormat(code) else selected

    // null = numéro vide ou incompatible avec le format choisi.
    val preview by produceState<Bitmap?>(initialValue = null, code, format) {
        val rendered = withContext(Dispatchers.Default) { BarcodeRenderer.renderExact(code, format, 512) }
        value = rendered
    }
    val valid = preview != null

    val confirm = { if (valid) onConfirm(code, format) }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.manual_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.manual_hint),
                style = MaterialTheme.typography.bodyMedium,
            )

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.manual_number_label)) },
                singleLine = true,
                isError = code.isNotEmpty() && !valid,
                supportingText = {
                    if (code.isNotEmpty() && !valid) {
                        Text(stringResource(R.string.manual_invalid, barcodeFormatLabel(format)))
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (selected in NUMERIC_FORMATS) KeyboardType.Number else KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { confirm() }),
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.format_label), style = MaterialTheme.typography.titleMedium)
                Box {
                    OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            if (selected == AUTO_FORMAT) {
                                stringResource(R.string.format_auto_with, barcodeFormatLabel(format))
                            } else {
                                barcodeFormatLabel(selected)
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        MANUAL_FORMATS.forEach { (value, _) ->
                            DropdownMenuItem(
                                text = { Text(barcodeFormatLabel(value)) },
                                onClick = {
                                    selected = value
                                    menuOpen = false
                                },
                            )
                        }
                    }
                }
                Text(
                    stringResource(R.string.format_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                contentAlignment = Alignment.Center,
            ) {
                preview?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = stringResource(R.string.preview_desc),
                        modifier = Modifier
                            .widthIn(max = 240.dp)
                            .fillMaxWidth()
                            .aspectRatio(bmp.width.toFloat() / bmp.height)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(8.dp),
                    )
                }
            }

            Button(
                onClick = confirm,
                enabled = valid,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.validate)) }

            TextButton(
                onClick = onScanInstead,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) { Text(stringResource(R.string.scan_instead)) }
        }
    }
}
