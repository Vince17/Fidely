package com.vincentb.fidely.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.vincentb.fidely.R

/**
 * Bouton des écrans de scan : lit le code d'une image de la galerie, ou affiche « Aucun code détecté » dans [snackbar].
 *
 * @param onPicking vrai pendant le choix de l'image, pour mettre la caméra en pause
 */
@Composable
fun GalleryScanButton(
    reading: Boolean,
    viewModel: EditViewModel,
    snackbar: SnackbarHostState,
    onPicking: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val resources = LocalResources.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        onPicking(false)
        if (uri != null) viewModel.scanImage(uri)
    }
    LaunchedEffect(Unit) {
        viewModel.noCodeFound.collect { snackbar.showSnackbar(resources.getString(R.string.scan_no_code)) }
    }
    OutlinedButton(
        onClick = {
            snackbar.currentSnackbarData?.dismiss()
            onPicking(true)
            launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        enabled = !reading,
        modifier = modifier
    ) { Text(stringResource(if (reading) R.string.scan_gallery_reading else R.string.scan_gallery)) }
}
