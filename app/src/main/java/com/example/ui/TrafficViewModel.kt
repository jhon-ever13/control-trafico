package com.example.ui

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.db.AppDatabase
import com.example.data.model.TrafficRecord
import com.example.data.model.TrafficSession
import com.example.data.model.VehicleType
import com.example.data.repository.TrafficRepository
import com.example.util.CsvExporter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TrafficUiState(
    val activeSession: TrafficSession? = null,
    val records: List<TrafficRecord> = emptyList(),
    val allSessions: List<TrafficSession> = emptyList(),
    val counts: Map<String, Int> = emptyMap(),
    val totalCount: Int = 0,
    val lastAddedVehicle: VehicleType? = null,
    val lastAddedMessage: String? = null,
    val isExportDialogOpen: Boolean = false,
    val exportCsvContent: String? = null,
    val exportFileName: String? = null,
    val exportSession: TrafficSession? = null,
    val exportRecordsCount: Int = 0,
    val statusMessage: String? = null
)

class TrafficViewModel(
    application: Application,
    private val repository: TrafficRepository
) : AndroidViewModel(application) {

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = application.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            application.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _lastAddedVehicle = MutableStateFlow<VehicleType?>(null)
    private val _lastAddedMessage = MutableStateFlow<String?>(null)
    private var clearLastAddedJob: Job? = null

    private val _isExportDialogOpen = MutableStateFlow(false)
    private val _exportCsvContent = MutableStateFlow<String?>(null)
    private val _exportFileName = MutableStateFlow<String?>(null)
    private val _exportSession = MutableStateFlow<TrafficSession?>(null)
    private val _exportRecordsCount = MutableStateFlow(0)

    val activeSession: StateFlow<TrafficSession?> = repository.activeSession
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val allSessions: StateFlow<List<TrafficSession>> = repository.allSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val sessionRecords: StateFlow<List<TrafficRecord>> = repository.activeSession
        .flatMapLatest { session ->
            if (session != null) {
                repository.recordsForSession(session.id)
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isExportDialogOpen = _isExportDialogOpen.asStateFlow()
    val exportCsvContent = _exportCsvContent.asStateFlow()
    val exportFileName = _exportFileName.asStateFlow()
    val exportSession = _exportSession.asStateFlow()
    val exportRecordsCount = _exportRecordsCount.asStateFlow()
    val statusMessage = _statusMessage.asStateFlow()
    val lastAddedVehicle = _lastAddedVehicle.asStateFlow()
    val lastAddedMessage = _lastAddedMessage.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureActiveSession()
        }
    }

    private fun triggerHaptic(durationMs: Long = 40) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(durationMs)
            }
        } catch (_: Exception) {}
    }

    fun countVehicle(vehicleType: VehicleType, note: String = "") {
        viewModelScope.launch {
            val session = repository.ensureActiveSession()
            val record = repository.countVehicle(
                sessionId = session.id,
                vehicleType = vehicleType,
                location = session.locationName,
                direction = session.direction,
                note = note
            )
            triggerHaptic(45)
            _lastAddedVehicle.value = vehicleType
            _lastAddedMessage.value = "+1 ${vehicleType.displayName} registrado a las ${record.dateTimeFormatted.takeLast(8)}"
            clearLastAddedJob?.cancel()
            clearLastAddedJob = viewModelScope.launch {
                delay(2_200)
                _lastAddedVehicle.value = null
                _lastAddedMessage.value = null
            }
        }
    }

    fun undoLast(vehicleType: VehicleType? = null) {
        viewModelScope.launch {
            val session = repository.getActiveSessionSync() ?: return@launch
            val removed = repository.undoLastVehicle(session.id, vehicleType)
            if (removed != null) {
                triggerHaptic(60)
                _statusMessage.value = "Deshecho: -1 ${removed.vehicleDisplayName}"
            } else {
                _statusMessage.value = "No hay registros previos para deshacer"
            }
        }
    }

    fun deleteRecord(recordId: Long) {
        viewModelScope.launch {
            repository.deleteRecordById(recordId)
            _statusMessage.value = "Registro eliminado"
        }
    }

    fun startNewSession(
        locationName: String,
        direction: String,
        observerName: String = "",
        notes: String = ""
    ) {
        viewModelScope.launch {
            val session = repository.startNewSession(locationName, direction, observerName, notes)
            _statusMessage.value = "Nueva sesión iniciada: ${session.locationName}"
        }
    }

    fun finishCurrentSession() {
        viewModelScope.launch {
            val session = repository.getActiveSessionSync() ?: return@launch
            repository.finishCurrentSession(session.id)
            _statusMessage.value = "Sesión finalizada"
        }
    }

    fun resumeSession(sessionId: Long) {
        viewModelScope.launch {
            repository.resumeSession(sessionId)
            _statusMessage.value = "Sesión activada"
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
            _statusMessage.value = "Sesión y registros eliminados"
        }
    }

    fun clearSessionRecords(sessionId: Long) {
        viewModelScope.launch {
            repository.clearSessionRecords(sessionId)
            _statusMessage.value = "Conteo reiniciado a 0 para esta sesión"
        }
    }

    fun updateSessionDetails(locationName: String, direction: String) {
        viewModelScope.launch {
            val session = repository.getActiveSessionSync() ?: return@launch
            repository.updateSessionDetails(
                session.copy(
                    locationName = locationName.trim(),
                    direction = direction.trim()
                )
            )
            _statusMessage.value = "Punto de control actualizado"
        }
    }

    fun prepareExportForActiveSession() {
        viewModelScope.launch {
            val session = repository.getActiveSessionSync()
            if (session == null) {
                _statusMessage.value = "No hay sesión activa para exportar"
                return@launch
            }
            val (_, records) = repository.getSessionWithRecordsSync(session.id)
            val csv = CsvExporter.buildCsvContent(session, records)
            val fileName = CsvExporter.generateFileName(session)

            _exportSession.value = session
            _exportRecordsCount.value = records.size
            _exportCsvContent.value = csv
            _exportFileName.value = fileName
            _isExportDialogOpen.value = true
        }
    }

    fun prepareExportForSession(sessionId: Long) {
        viewModelScope.launch {
            val (session, records) = repository.getSessionWithRecordsSync(sessionId)
            val csv = CsvExporter.buildCsvContent(session, records)
            val fileName = CsvExporter.generateFileName(session)

            _exportSession.value = session
            _exportRecordsCount.value = records.size
            _exportCsvContent.value = csv
            _exportFileName.value = fileName
            _isExportDialogOpen.value = true
        }
    }

    fun prepareExportAllRecords() {
        viewModelScope.launch {
            val (session, records) = repository.getAllDataSync()
            val csv = CsvExporter.buildCsvContent(null, records)
            val fileName = "todos_los_aforos_trafico.csv"

            _exportSession.value = session
            _exportRecordsCount.value = records.size
            _exportCsvContent.value = csv
            _exportFileName.value = fileName
            _isExportDialogOpen.value = true
        }
    }

    fun dismissExportDialog() {
        _isExportDialogOpen.value = false
        _exportCsvContent.value = null
        _exportFileName.value = null
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val db = AppDatabase.getInstance(application)
            val repo = TrafficRepository(db.trafficDao())
            return TrafficViewModel(application, repo) as T
        }
    }
}
