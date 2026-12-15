package com.autochef.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.autochef.app.AutoChefUiState
import com.autochef.app.domain.DetectedIngredient
import com.autochef.app.domain.ExpiryOcr
import com.autochef.app.domain.FoodItem
import com.autochef.app.domain.ItemCategory
import com.autochef.app.domain.ItemSource
import com.autochef.app.domain.SeedData
import com.autochef.app.domain.StorageZone
import com.autochef.app.vision.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import java.io.File
import java.time.LocalDate

@Composable
fun AddItemScreen(
    state: AutoChefUiState,
    onBack: () -> Unit,
    onSave: (FoodItem) -> Unit,
    onConfirmDetections: (List<DetectedIngredient>) -> Unit,
    onDiscardDetections: () -> Unit,
    onPhotoUri: (Uri) -> Unit,
    onDemoScan: () -> Unit,
    onBarcode: (String) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var emoji by remember { mutableStateOf("🥫") }
    var qty by remember { mutableStateOf("1") }
    var unit by remember { mutableStateOf("pc") }
    var category by remember { mutableStateOf(ItemCategory.OTHER) }
    var zone by remember { mutableStateOf(StorageZone.PANTRY) }
    var expiryDays by remember { mutableStateOf("") } // blank = none
    var showCamera by remember { mutableStateOf(false) }
    var showBarcode by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    var hasCameraPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPermission = granted
        if (!granted) cameraError = "Camera permission denied. Manual entry still works fine!"
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) onPhotoUri(uri)
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("➕ Add to kitchen", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Manual entry is the accuracy baseline. Photo scan proposes items — you confirm before anything is saved.",
            style = MaterialTheme.typography.bodyMedium
        )

        // ---- Scan actions ----
        Text("📷 Scan", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    if (hasCameraPermission) showCamera = true
                    else permissionLauncher.launch(Manifest.permission.CAMERA)
                },
                modifier = Modifier.weight(1f)
            ) { Text("📷 Fridge photo") }
            OutlinedButton(onClick = { galleryLauncher.launch("image/*") }, modifier = Modifier.weight(1f)) {
                Text("🖼️ Gallery")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    if (hasCameraPermission) showBarcode = true
                    else permissionLauncher.launch(Manifest.permission.CAMERA)
                },
                modifier = Modifier.weight(1f)
            ) { Text("🔢 Barcode") }
            OutlinedButton(onClick = onDemoScan, modifier = Modifier.weight(1f)) {
                Text("✨ Demo scan")
            }
        }
        cameraError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        if (showCamera) {
            CameraCaptureBox(
                onPhoto = { uri ->
                    showCamera = false
                    onPhotoUri(uri)
                },
                onError = { msg ->
                    showCamera = false
                    cameraError = msg
                },
                onClose = { showCamera = false }
            )
        }
        if (showBarcode) {
            BarcodeScanBox(
                onCode = { code ->
                    showBarcode = false
                    onBarcode(code)
                },
                onClose = { showBarcode = false }
            )
        }

        if (state.detecting) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator()
                Text("Looking at your photo… 🔍")
            }
        }

        // ---- Pending detections (confirm UI) ----
        if (state.pendingDetections.isNotEmpty()) {
            // Editable expiry per card (keyed by index): OCR proposes, Senpai edits — confirm-before-save.
            val expiryEdits = remember(state.pendingDetections) {
                mutableStateMapOf<Int, String>().apply {
                    state.pendingDetections.forEachIndexed { i, d -> put(i, ExpiryOcr.formatEditable(d.expiryEpochDay)) }
                }
            }
            Text("👀 We spotted these — check & confirm:", style = MaterialTheme.typography.titleMedium)
            state.pendingDetections.forEachIndexed { idx, d ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${d.emoji} ${d.name} · ${(d.confidence * 100).toInt()}% · ${d.zone.label}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(d.source.label, style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedTextField(
                            value = expiryEdits[idx] ?: "",
                            onValueChange = { expiryEdits[idx] = it },
                            label = { Text("Expires (yyyy-MM-dd, blank = none)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (d.expiryRaw.isNotBlank()) {
                            Text(
                                "🏷️ Read on label: ${d.expiryRaw} — fix it above if OCR misread it",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = {
                    onConfirmDetections(state.pendingDetections.mapIndexed { i, d ->
                        d.copy(expiryEpochDay = ExpiryOcr.parseEditableField(expiryEdits[i] ?: ""))
                    })
                }, modifier = Modifier.weight(1f)) {
                    Text("✓ Add all to kitchen")
                }
                OutlinedButton(onClick = onDiscardDetections, modifier = Modifier.weight(1f)) {
                    Text("Discard")
                }
            }
            Text(
                "Tip: rename or adjust any item after adding — manual edits always win.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        // ---- Manual form ----
        Text("✍️ Or type it in (most accurate)", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it; emoji = SeedData.emojiFor(it) },
            label = { Text("Ingredient name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = emoji, onValueChange = { emoji = it },
                label = { Text("Emoji") }, singleLine = true,
                modifier = Modifier.weight(0.35f)
            )
            OutlinedTextField(
                value = qty, onValueChange = { qty = it },
                label = { Text("Qty") }, singleLine = true,
                modifier = Modifier.weight(0.3f)
            )
            OutlinedTextField(
                value = unit, onValueChange = { unit = it },
                label = { Text("Unit (pc, kg, L…)") }, singleLine = true,
                modifier = Modifier.weight(0.5f)
            )
        }
        OutlinedTextField(
            value = expiryDays,
            onValueChange = { expiryDays = it.filter { c -> c.isDigit() } },
            label = { Text("Expires in (days, blank = none)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Text("Category", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ItemCategory.entries.take(5).forEach { c ->
                FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c.label) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ItemCategory.entries.drop(5).forEach { c ->
                FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c.label) })
            }
        }

        Text("Storage zone", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StorageZone.entries.forEach { z ->
                FilterChip(selected = zone == z, onClick = { zone = z }, label = { Text("${zoneIcon(z)} ${z.label}") })
            }
        }

        Button(
            onClick = {
                val qtyVal = qty.toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
                val days = expiryDays.toIntOrNull()
                onSave(
                    FoodItem(
                        name = name.trim().ifBlank { "Ingredient" },
                        emoji = emoji.ifBlank { "🥫" },
                        quantity = qtyVal,
                        unit = unit.ifBlank { "pc" },
                        category = category,
                        zone = zone,
                        expiryEpochDay = days?.let { LocalDate.now().plusDays(it.toLong()).toEpochDay() },
                        source = ItemSource.MANUAL
                    )
                )
                onBack()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save to kitchen 🏠") }

        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
    }
}

@Composable
private fun CameraCaptureBox(
    onPhoto: (Uri) -> Unit,
    onError: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { androidx.camera.view.PreviewView(context) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val cameraProvider = future.get()
            provider = cameraProvider
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            imageCapture = capture
            runCatching {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture
                )
            }.onFailure { e -> onError("Camera unavailable: ${e.message}") }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            provider?.unbindAll()
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("📷 Point at your fridge / cabinet", style = MaterialTheme.typography.titleSmall)
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxWidth().height(260.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val capture = imageCapture
                        if (capture == null) { onError("Camera not ready yet — wait a second and retry."); return@Button }
                        val file = File(context.cacheDir, "fridge-${System.currentTimeMillis()}.jpg")
                        val opts = ImageCapture.OutputFileOptions.Builder(file).build()
                        capture.takePicture(
                            opts,
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                    onPhoto(Uri.fromFile(file))
                                }
                                override fun onError(exception: ImageCaptureException) {
                                    onError("Photo failed: ${exception.message}")
                                }
                            }
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("📸 Snap") }
                OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) { Text("Close") }
            }
        }
    }
}

@Composable
private fun BarcodeScanBox(onCode: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { androidx.camera.view.PreviewView(context) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var handled by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val cameraProvider = future.get()
            provider = cameraProvider
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val scanner = BarcodeScanning.getClient()
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(ContextCompat.getMainExecutor(context)) { proxy: ImageProxy ->
                val media = proxy.image
                if (!handled && media != null) {
                    val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                    scanner.process(image)
                        .addOnSuccessListener { barcodes ->
                            val raw = barcodes.firstOrNull()?.rawValue
                            if (raw != null) { handled = true; onCode(raw) }
                        }
                        .addOnCompleteListener { proxy.close() }
                } else {
                    proxy.close()
                }
            }
            runCatching {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
                )
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose { provider?.unbindAll() }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🔢 Point at a barcode", style = MaterialTheme.typography.titleSmall)
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxWidth().height(220.dp))
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Close") }
        }
    }
}
