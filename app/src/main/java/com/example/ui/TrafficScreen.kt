package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.VehicleType
import com.example.ui.components.CameraTrafficScreen
import com.example.ui.components.ExportCsvDialog
import com.example.ui.components.RecentRecordsSection
import com.example.ui.components.SessionConfigDialog
import com.example.ui.components.TrafficHistoryDialog
import com.example.ui.components.VehicleCounterCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrafficScreen(
    viewModel: TrafficViewModel,
    modifier: Modifier = Modifier
) {
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val allSessions by viewModel.allSessions.collectAsStateWithLifecycle()
    val records by viewModel.sessionRecords.collectAsStateWithLifecycle()

    val isExportDialogOpen by viewModel.isExportDialogOpen.collectAsStateWithLifecycle()
    val exportCsvContent by viewModel.exportCsvContent.collectAsStateWithLifecycle()
    val exportFileName by viewModel.exportFileName.collectAsStateWithLifecycle()
    val exportSession by viewModel.exportSession.collectAsStateWithLifecycle()
    val exportRecordsCount by viewModel.exportRecordsCount.collectAsStateWithLifecycle()

    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val lastAddedMessage by viewModel.lastAddedMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    var showConfigDialog by remember { mutableStateOf(false) }
    var isStartingNewSession by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var isCameraMode by remember { mutableStateOf(false) }

    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    if (isCameraMode) {
        Box(modifier = modifier.fillMaxSize()) {
            CameraTrafficScreen(
                viewModel = viewModel,
                onCloseCamera = { isCameraMode = false },
                onOpenExportDialog = { viewModel.prepareExportForActiveSession() },
                modifier = Modifier.fillMaxSize()
            )

            if (isExportDialogOpen && exportCsvContent != null && exportFileName != null) {
                ExportCsvDialog(
                    session = exportSession,
                    recordsCount = exportRecordsCount,
                    csvContent = exportCsvContent!!,
                    suggestedFileName = exportFileName!!,
                    onDismiss = { viewModel.dismissExportDialog() }
                )
            }
        }
        return
    }

    // Live counts per vehicle type
    val countsByType = remember(records) {
        records.groupingBy { it.vehicleCode }.eachCount()
    }
    val totalCount = records.size

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Traffic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Control de Tráfico",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Aforo vehicular urbano",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    // Camera automatic mode button
                    IconButton(
                        onClick = { isCameraMode = true },
                        modifier = Modifier.testTag("btn_top_open_camera")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = "Modo Cámara IA",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Historial button
                    IconButton(
                        onClick = { showHistoryDialog = true },
                        modifier = Modifier.testTag("btn_open_history")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = "Historial de aforos",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // Export / Download CSV button in top bar
                    IconButton(
                        onClick = { viewModel.prepareExportForActiveSession() },
                        modifier = Modifier.testTag("btn_top_export_csv")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = "Descargar CSV",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            // Sticky Bottom Action Bar with Big CSV Download button & Undo
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .widthIn(max = 600.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Undo last button
                    OutlinedButton(
                        onClick = { viewModel.undoLast(null) },
                        enabled = totalCount > 0,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("btn_global_undo"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Deshacer último",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Deshacer")
                    }

                    // Big "Descargar CSV" Button
                    Button(
                        onClick = { viewModel.prepareExportForActiveSession() },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("btn_bottom_export_csv"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Descargar CSV ($totalCount)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Session Info & Location Header
            item {
                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("session_info_card"),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        isStartingNewSession = false
                                        showConfigDialog = true
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Place,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = activeSession?.locationName ?: "Punto de Control Principal",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Sentido: ${activeSession?.direction ?: "Ambos sentidos"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    isStartingNewSession = false
                                    showConfigDialog = true
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "Editar ubicación",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Stats summary pill: Total & New session button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Total Vehículos:",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = totalCount.toString(),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    isStartingNewSession = true
                                    showConfigDialog = true
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("btn_new_session")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Nueva Sesión",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }

                        if (activeSession != null) {
                            TextButton(
                                onClick = { viewModel.finishCurrentSession() },
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .testTag("btn_finish_session")
                            ) {
                                Text("Finalizar sesión")
                            }
                        }

                        // Last added indicator feedback
                        AnimatedVisibility(
                            visible = lastAddedMessage != null,
                            enter = fadeIn() + slideInVertically(),
                            exit = fadeOut() + slideOutVertically()
                        ) {
                            lastAddedMessage?.let { msg ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color(0xFF0D9488)
                                )
                            }
                        }
                    }
                }
            }

            // Camera Automatic Counting Mode Banner
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { isCameraMode = true }
                        .testTag("banner_camera_mode")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Aforo Automático por Cámara",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Cuenta vehículos que cruzan una línea virtual",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Abrir cámara",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Section Label for Counter Tiles
            item {
                Text(
                    text = "Control por Tipo de Vehículo",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            items(VehicleType.entries.size) { index ->
                val vehicleType = VehicleType.entries[index]
                val count = countsByType[vehicleType.code] ?: 0
                val pct = if (totalCount > 0) (count.toFloat() / totalCount.toFloat()) * 100f else 0f

                VehicleCounterCard(
                    vehicleType = vehicleType,
                    count = count,
                    percentage = pct,
                    onIncrement = { viewModel.countVehicle(vehicleType) },
                    onDecrement = { viewModel.undoLast(vehicleType) }
                )
            }

            // Recent activity log & Reset button
            item {
                Spacer(modifier = Modifier.height(4.dp))
                RecentRecordsSection(
                    records = records,
                    onDeleteRecord = { id -> viewModel.deleteRecord(id) },
                    onResetCurrentSession = {
                        activeSession?.let { s -> viewModel.clearSessionRecords(s.id) }
                    }
                )
            }
        }
    }

    // Export CSV Dialog
    if (isExportDialogOpen && exportCsvContent != null && exportFileName != null) {
        ExportCsvDialog(
            session = exportSession,
            recordsCount = exportRecordsCount,
            csvContent = exportCsvContent!!,
            suggestedFileName = exportFileName!!,
            onDismiss = { viewModel.dismissExportDialog() }
        )
    }

    // Session Config Dialog
    if (showConfigDialog) {
        SessionConfigDialog(
            currentSession = activeSession,
            isStartingNew = isStartingNewSession,
            onConfirm = { loc, dir, obs, not ->
                if (isStartingNewSession) {
                    viewModel.startNewSession(loc, dir, obs, not)
                } else {
                    viewModel.updateSessionDetails(loc, dir)
                }
                showConfigDialog = false
            },
            onDismiss = { showConfigDialog = false }
        )
    }

    // History Dialog
    if (showHistoryDialog) {
        TrafficHistoryDialog(
            sessions = allSessions,
            activeSessionId = activeSession?.id,
            onResumeSession = { id ->
                viewModel.resumeSession(id)
                showHistoryDialog = false
            },
            onDeleteSession = { id -> viewModel.deleteSession(id) },
            onExportSession = { id ->
                viewModel.prepareExportForSession(id)
                showHistoryDialog = false
            },
            onExportAll = {
                viewModel.prepareExportAllRecords()
                showHistoryDialog = false
            },
            onDismiss = { showHistoryDialog = false }
        )
    }
}
