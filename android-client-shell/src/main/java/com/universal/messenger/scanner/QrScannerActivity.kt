package com.universal.messenger.scanner

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.universal.messenger.network.ConnectionBundleParser
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import java.util.concurrent.Executors

class QrScannerActivity : ComponentActivity() {
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val barcodeScanner: BarcodeScanner = BarcodeScanning.getClient()
    private var cameraProvider: ProcessCameraProvider? = null
    private var completed = false
    private var cameraStarted = false
    private lateinit var previewView: PreviewView

    private var statusMessage by mutableStateOf("Point the camera at an Awwal setup QR.")
    private var permissionDenied by mutableStateOf(false)

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionDenied = !granted
        if (granted) {
            statusMessage = "Looking for a setup code…"
            startCameraWhenReady()
        } else {
            statusMessage = "Camera access is needed to scan setup QR codes."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            UniversalMessengerTheme {
                QrScannerScreen(
                    statusMessage = statusMessage,
                    permissionDenied = permissionDenied,
                    onClose = {
                        setResult(Activity.RESULT_CANCELED)
                        finish()
                    },
                    onTryAgain = { requestCameraPermission() },
                    onOpenSettings = { openAppSettings() },
                    onPreviewReady = { view ->
                        previewView = view
                        if (hasCameraPermission()) startCameraWhenReady()
                    }
                )
            }
        }

        if (hasCameraPermission()) {
            statusMessage = "Looking for a setup code…"
        } else {
            requestCameraPermission()
        }
    }

    private fun requestCameraPermission() {
        permissionDenied = false
        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

    private fun startCameraWhenReady() {
        if (!::previewView.isInitialized || cameraStarted || !hasCameraPermission()) return
        cameraStarted = true
        startCamera()
    }

    @OptIn(ExperimentalGetImage::class)
    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val provider = runCatching { cameraProviderFuture.get() }.getOrElse { error ->
                cameraStarted = false
                statusMessage = "Camera could not start. ${error.message.orEmpty()}"
                return@addListener
            }
            cameraProvider = provider
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val analyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analyzer.setAnalyzer(cameraExecutor) { imageProxy ->
                val mediaImage = imageProxy.image
                if (mediaImage == null || completed) {
                    imageProxy.close()
                    return@setAnalyzer
                }
                val image = InputImage.fromMediaImage(
                    mediaImage,
                    imageProxy.imageInfo.rotationDegrees
                )
                barcodeScanner.process(image)
                    .addOnSuccessListener { barcodes ->
                        val setupLink = barcodes.firstNotNullOfOrNull { barcode ->
                            barcode.rawValue?.takeIf { value ->
                                barcode.format == Barcode.FORMAT_QR_CODE &&
                                    looksLikeAwwalSetup(value)
                            }
                        }
                        when {
                            setupLink != null && !completed -> {
                                completed = true
                                statusMessage = "Setup code found."
                                setResult(
                                    Activity.RESULT_OK,
                                    Intent().putExtra(EXTRA_SETUP_LINK, setupLink)
                                )
                                finish()
                            }
                            barcodes.isNotEmpty() -> {
                                statusMessage = "That QR is not an Awwal setup code."
                            }
                        }
                    }
                    .addOnFailureListener {
                        statusMessage = "The code could not be read. Hold the phone steady and try again."
                    }
                    .addOnCompleteListener { imageProxy.close() }
            }

            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analyzer
                )
            }.onFailure { error ->
                cameraStarted = false
                statusMessage = "Camera could not start. ${error.message.orEmpty()}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun openAppSettings() {
        startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                "package:$packageName".toUri()
            )
        )
    }

    override fun onResume() {
        super.onResume()
        if (hasCameraPermission()) {
            permissionDenied = false
            statusMessage = "Looking for a setup code…"
            startCameraWhenReady()
        }
    }

    override fun onDestroy() {
        cameraProvider?.unbindAll()
        barcodeScanner.close()
        cameraExecutor.shutdown()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SETUP_LINK = "awwal_setup_link"

        internal fun looksLikeAwwalSetup(value: String): Boolean =
            ConnectionBundleParser.parsePaste(value)?.setupCode?.isNotBlank() == true
    }
}

@Composable
private fun QrScannerScreen(
    statusMessage: String,
    permissionDenied: Boolean,
    onClose: () -> Unit,
    onTryAgain: () -> Unit,
    onOpenSettings: () -> Unit,
    onPreviewReady: (PreviewView) -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val largeText = LocalDensity.current.fontScale >= 1.5f
        val scanFrameSize = minOf(maxWidth - 48.dp, maxHeight * 0.42f).coerceAtLeast(160.dp)
        if (!permissionDenied) {
            AndroidView(
                factory = { context ->
                    PreviewView(context).also(onPreviewReady)
                },
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(scanFrameSize)
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Transparent,
                    shape = MaterialTheme.shapes.extraExtraLarge,
                    border = BorderStroke(
                        width = 3.dp,
                        color = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {}
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Close scanner",
                    tint = Color.White
                )
            }
            Text(
                text = "Scan setup QR",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(start = 8.dp)
            )
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.62f)
                .navigationBarsPadding()
                .padding(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraLarge
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!largeText) {
                    Surface(
                        modifier = Modifier.size(52.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (permissionDenied) {
                                    Icons.Filled.Settings
                                } else {
                                    Icons.Filled.QrCodeScanner
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                Text(
                    text = if (permissionDenied) "Camera access required" else "Scan your gateway code",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                if (permissionDenied) {
                    Button(
                        onClick = onTryAgain,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Try again")
                    }
                    OutlinedButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open app settings")
                    }
                }
            }
        }
    }
}
