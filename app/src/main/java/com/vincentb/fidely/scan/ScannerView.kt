package com.vincentb.fidely.scan

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vincentb.fidely.R
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Aperçu caméra + détection de QR codes et codes-barres.
 * Appelle [onCode] avec le contenu brut et le nom du format (compatible ZXing) : une seule fois, ou pour chaque
 * nouveau code si [continuous]. L'aperçu reste affiché mais rien n'est lu tant que [paused] est vrai.
 */
@Composable
fun ScannerView(
    onCode: (code: String, format: String) -> Unit,
    modifier: Modifier = Modifier,
    continuous: Boolean = false,
    paused: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    if (!hasPermission) {
        Column(
            modifier = modifier.padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                stringResource(R.string.camera_needed),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge
            )
            Button(
                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                modifier = Modifier.padding(top = 16.dp)
            ) { Text(stringResource(R.string.camera_allow)) }
        }
        return
    }

    val analysisExecutor: ExecutorService = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember { BarcodeAnalyzer(ContextCompat.getMainExecutor(context), continuous, onCode) }
    SideEffect { analyzer.paused = paused }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            // Important : la caméra reste sinon liée à l'activité après la fermeture de l'écran de scan.
            cameraProvider?.unbindAll()
            analyzer.close()
            analysisExecutor.shutdown()
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val future = ProcessCameraProvider.getInstance(ctx)
                future.addListener({
                    val provider = future.get()
                    cameraProvider = provider

                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    // 640 × 480 par défaut : trop peu pour que ZXing lise un code-barres dense.
                    val resolution = ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(1280, 720),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                            )
                        )
                        .build()
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(resolution)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(analysisExecutor, analyzer) }

                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )

        // Cadre de visée
        Surface(
            modifier = Modifier
                .align(Alignment.Center)
                .size(260.dp),
            color = Color.Transparent,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(3.dp, Color.White)
        ) {}

        Text(
            stringResource(R.string.scan_hint),
            color = Color.White,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(32.dp)
        )
    }
}

/** Cherche un code dans chaque image de la caméra ; [onResult] est appelé pour le premier seulement, sauf si [continuous], sur [callbackExecutor]. */
private class BarcodeAnalyzer(
    private val callbackExecutor: Executor,
    private val continuous: Boolean,
    private val onResult: (code: String, format: String) -> Unit
) : ImageAnalysis.Analyzer {

    private val decoder = BarcodeDecoder()

    @Volatile
    var paused = false

    @Volatile
    private var done = false

    /** Un billet reste plusieurs images devant l'appareil : il n'est signalé qu'une fois. */
    private var lastText: String? = null

    @Volatile
    private var closed = false

    override fun analyze(imageProxy: ImageProxy) {
        // L'image doit toujours être libérée, sinon CameraX n'en envoie plus.
        val hit = imageProxy.use { if (done || closed || paused) null else decoder.decode(it.toGrayImage()) } ?: return
        if (hit.text == lastText) return
        lastText = hit.text
        done = !continuous
        callbackExecutor.execute { if (!closed) onResult(hit.text, hit.format) }
    }

    fun close() {
        closed = true
    }
}

/** Plan de luminance (Y) de l'image, remis à l'endroit. */
private fun ImageProxy.toGrayImage(): GrayImage {
    val plane = planes[0]
    val buffer = plane.buffer
    val pixels = ByteArray(width * height)
    for (y in 0 until height) {
        // Chaque ligne peut être suivie d'octets de remplissage (rowStride > width).
        buffer.position(y * plane.rowStride)
        buffer.get(pixels, y * width, width)
    }
    return GrayImage(pixels, width, height).rotated(imageInfo.rotationDegrees)
}
