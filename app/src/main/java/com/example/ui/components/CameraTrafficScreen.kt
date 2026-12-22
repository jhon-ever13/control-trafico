package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.camera.DetectedVehicle
import com.example.camera.DetectionDirection
import com.example.camera.TrafficVisionTracker
import com.example.camera.YoloDetectorStatus
import com.example.data.model.VehicleType
import com.example.ui.TrafficViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CameraTrafficScreen(
    viewModel: TrafficViewModel,
    onCloseCamera: () -> Unit,
    onOpenExportDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var headerHeight by remember { mutableStateOf(0.dp) }
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    // Auto-request camera permission immediately when entering camera mode
    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val records by viewModel.sessionRecords.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()

    var isFrontCamera by remember { mutableStateOf(false) }
    var isTorchEnabled by remember { mutableStateOf(false) }
    var isYoloAiEnabled by remember { mutableStateOf(true) }
    var autoCountWithYolo by remember { mutableStateOf(true) }
    var showYoloBoxes by remember { mutableStateOf(true) }

    var lineY by remember { mutableFloatStateOf(0.50f) }
    var selectedDirection by remember { mutableStateOf(DetectionDirection.TOP_TO_BOTTOM) }
    var showCalibrationPanel by remember { mutableStateOf(false) }

    var isLineFlashing by remember { mutableStateOf(false) }
    var lastDetectedText by remember { mutableStateOf<String?>(null) }
    var liveDetections by remember { mutableStateOf<List<DetectedVehicle>>(emptyList()) }
    var sourceAspectRatio by remember { mutableFloatStateOf(3f / 4f) }
    var detectorStatus by remember { mutableStateOf(YoloDetectorStatus.IDLE) }
    var detectorError by remember { mutableStateOf<String?>(null) }

    fun registerVehicle(vehicleType: VehicleType, note: String = "Cámara") {
        viewModel.countVehicle(vehicleType, note = note)
        lastDetectedText = "+1 ${vehicleType.displayName}"
        isLineFlashing = true
        scope.launch {
            delay(650)
            isLineFlashing = false
        }
    }

    // TrafficVisionTracker automatically counts when a YOLO11-tracked vehicle crosses the line
    val tracker = remember {
        TrafficVisionTracker(
            onVehicleCounted = { vType ->
                if (autoCountWithYolo) {
                    registerVehicle(vType, note = "YOLO11 IA")
                }
            }
        )
    }

    LaunchedEffect(lineY, selectedDirection, autoCountWithYolo, isYoloAiEnabled, detectorStatus) {
        tracker.lineY = lineY
        tracker.direction = selectedDirection
        tracker.isDetectionActive = isYoloAiEnabled &&
            autoCountWithYolo &&
            detectorStatus == YoloDetectorStatus.READY
    }

    val countsByType = remember(records) {
        records.groupingBy { it.vehicleCode }.eachCount()
    }
    val totalCount = records.size

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {

        // 1. REAL ANDROID CAMERA VIEWFINDER WITH LIVE YOLO11 INFERENCE
        if (hasCameraPermission) {
            CameraViewfinder(
                isFrontCamera = isFrontCamera,
                isTorchEnabled = isTorchEnabled,
                isYoloEnabled = isYoloAiEnabled,
                onYoloDetections = { frame ->
                    liveDetections = frame.vehicles
                    sourceAspectRatio = frame.sourceAspectRatio
                    tracker.processDetections(frame.vehicles)
                },
                onDetectorStatusChanged = { status, message ->
                    detectorStatus = status
                    detectorError = message
                    if (status != YoloDetectorStatus.READY) {
                        liveDetections = emptyList()
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // 2. Virtual Counting Line & YOLO11 Bounding Boxes
            CameraOverlay(
                lineY = lineY,
                direction = selectedDirection,
                isLineFlashing = isLineFlashing,
                lastDetectedText = lastDetectedText,
                detectedVehicles = liveDetections,
                showYoloBoxes = isYoloAiEnabled && showYoloBoxes,
                sourceAspectRatio = sourceAspectRatio,
                mirrorHorizontally = isFrontCamera,
                modifier = Modifier.fillMaxSize()
            )

            if (isYoloAiEnabled && detectorStatus == YoloDetectorStatus.ERROR) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                ) {
                    Text(
                        text = detectorError ?: "No se pudo iniciar el detector YOLO11",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            // Permission Request Card if not yet granted
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0F172A))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("camera_permission_card")
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = "Acceso a la Cámara en Vivo",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "Apunta la cámara de tu celular hacia la calle para que el modelo YOLO11 detecte y cuente los vehículos en tiempo real.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("btn_request_camera_perm"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Activar Cámara en Vivo")
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        OutlinedButton(
                            onClick = onCloseCamera,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Volver al Modo Manual")
                        }
                    }
                }
            }
        }

        // 3. Top Header Bar (Controls, YOLO Status, Flashlight, Lens Switch, CSV Export)
        Surface(
            color = Color.Black.copy(alpha = 0.75f),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .onSizeChanged { headerHeight = with(density) { it.height.toDp() } }
                .statusBarsPadding()
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onCloseCamera,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.2f))
                                .testTag("btn_back_to_manual")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Volver",
                                tint = Color.White
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = activeSession?.locationName ?: "Cámara en Vivo",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isYoloAiEnabled) Color(0xFF00E676).copy(alpha = 0.25f) else Color.Gray.copy(alpha = 0.3f)
                                ) {
                                    Text(
                                    text = when {
                                        !isYoloAiEnabled -> "YOLO OFF"
                                        detectorStatus == YoloDetectorStatus.READY ->
                                            "YOLO11 LISTO · ${liveDetections.size}"
                                        detectorStatus == YoloDetectorStatus.ERROR -> "YOLO ERROR"
                                        else -> "CARGANDO IA"
                                    },
                                    color = when {
                                        !isYoloAiEnabled -> Color.LightGray
                                        detectorStatus == YoloDetectorStatus.READY -> Color(0xFF00E676)
                                        detectorStatus == YoloDetectorStatus.ERROR -> Color(0xFFFF8A80)
                                        else -> Color(0xFFFFD54F)
                                    },
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Total aforado: $totalCount vehículos",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF00E676)
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Toggle YOLO11 IA
                        IconButton(
                            onClick = { isYoloAiEnabled = !isYoloAiEnabled },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (isYoloAiEnabled) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.2f))
                                .testTag("btn_toggle_yolo")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Psychology,
                                contentDescription = "YOLO11 IA",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Flashlight / Torch toggle
                        IconButton(
                            onClick = { isTorchEnabled = !isTorchEnabled },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (isTorchEnabled) Color(0xFFF59E0B) else Color.White.copy(alpha = 0.2f))
                                .testTag("btn_toggle_torch")
                        ) {
                            Icon(
                                imageVector = if (isTorchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                                contentDescription = "Linterna",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Switch camera (front/back lens)
                        IconButton(
                            onClick = { isFrontCamera = !isFrontCamera },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.2f))
                                .testTag("btn_switch_camera")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FlipCameraAndroid,
                                contentDescription = "Cambiar cámara",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Settings / Calibration
                        IconButton(
                            onClick = { showCalibrationPanel = !showCalibrationPanel },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (showCalibrationPanel) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.2f))
                                .testTag("btn_toggle_calibration")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = "Ajustar línea",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Export CSV
                        IconButton(
                            onClick = onOpenExportDialog,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .testTag("btn_camera_download_csv")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = "Descargar CSV",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VehicleType.entries.chunked(4).forEach { types ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            types.forEach { vType ->
                                val count = countsByType[vType.code] ?: 0
                                val vColor = Color(vType.colorHex)

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.Black.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, vColor.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { registerVehicle(vType) }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = vType.displayName,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                            color = Color.White.copy(alpha = 0.9f),
                                            maxLines = 1
                                        )
                                        Text(
                                            text = count.toString(),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = vColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Calibration & YOLO IA Configuration Drawer
        AnimatedVisibility(
            visible = showCalibrationPanel,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(top = headerHeight + 4.dp, start = 14.dp, end = 14.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xEE0F172A)),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Configuración YOLO11 y Línea de Aforo",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // YOLO11 Auto Counting Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Auto-conteo YOLO11 por cruce",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            Text(
                                text = "Registra +1 automáticamente al cruzar la línea",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        }
                        Switch(
                            checked = autoCountWithYolo,
                            onCheckedChange = { autoCountWithYolo = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Show Bounding Boxes Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Mostrar cajas detectoras en pantalla",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Switch(
                            checked = showYoloBoxes,
                            onCheckedChange = { showYoloBoxes = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Posición de Línea en la calle: ${(lineY * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    Slider(
                        value = lineY,
                        onValueChange = { lineY = it },
                        valueRange = 0.15f..0.85f,
                        modifier = Modifier.fillMaxWidth().testTag("slider_line_y")
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Sentido de circulación vehicular:",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = selectedDirection == DetectionDirection.TOP_TO_BOTTOM,
                            onClick = { selectedDirection = DetectionDirection.TOP_TO_BOTTOM },
                            label = { Text("▼ Bajando", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = Color.White,
                                labelColor = Color.White
                            )
                        )
                        FilterChip(
                            selected = selectedDirection == DetectionDirection.BOTTOM_TO_TOP,
                            onClick = { selectedDirection = DetectionDirection.BOTTOM_TO_TOP },
                            label = { Text("▲ Subiendo", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = Color.White,
                                labelColor = Color.White
                            )
                        )
                        FilterChip(
                            selected = selectedDirection == DetectionDirection.BIDIRECTIONAL,
                            onClick = { selectedDirection = DetectionDirection.BIDIRECTIONAL },
                            label = { Text("▲▼ Ambos", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = Color.White,
                                labelColor = Color.White
                            )
                        )
                    }
                }
            }
        }

        // 5. Tactile Bottom Fast-Tally Bar (100% accurate, zero false counts)
        Surface(
            color = Color.Black.copy(alpha = 0.75f),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Registro manual",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    IconButton(
                        onClick = { viewModel.undoLast(null) },
                        enabled = totalCount > 0,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.2f))
                            .testTag("btn_cam_undo")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Deshacer último",
                            tint = if (totalCount > 0) Color.White else Color.White.copy(alpha = 0.3f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VehicleType.entries.chunked(4).forEach { types ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            types.forEach { vType ->
                                val vColor = Color(vType.colorHex)
                                Button(
                                    onClick = { registerVehicle(vType) },
                                    colors = ButtonDefaults.buttonColors(containerColor = vColor),
                                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("btn_cam_register_${vType.code.lowercase()}")
                                ) {
                                    Text(
                                        text = vType.displayName,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
