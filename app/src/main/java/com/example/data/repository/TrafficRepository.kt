package com.example.data.repository

import com.example.data.dao.TrafficDao
import com.example.data.model.TrafficRecord
import com.example.data.model.TrafficSession
import com.example.data.model.VehicleType
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TrafficRepository(private val dao: TrafficDao) {

    private val dateFormatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    val allSessions: Flow<List<TrafficSession>> = dao.getAllSessions()
    val activeSession: Flow<TrafficSession?> = dao.getActiveSession()
    val allRecords: Flow<List<TrafficRecord>> = dao.getAllRecords()

    fun recordsForSession(sessionId: Long): Flow<List<TrafficRecord>> {
        return dao.getRecordsForSession(sessionId)
    }

    suspend fun getActiveSessionSync(): TrafficSession? {
        return dao.getActiveSessionSync()
    }

    suspend fun ensureActiveSession(): TrafficSession {
        val defaultSession = TrafficSession(
            locationName = "Punto de Control Principal",
            direction = "Ambos sentidos",
            startTime = System.currentTimeMillis(),
            notes = "Sesión inicial de conteo de tráfico",
            isActive = true
        )
        return dao.ensureActiveSession(defaultSession)
    }

    suspend fun startNewSession(
        locationName: String,
        direction: String,
        observerName: String,
        notes: String
    ): TrafficSession {
        val newSession = TrafficSession(
            locationName = locationName.ifBlank { "Punto de Control" },
            direction = direction.ifBlank { "Ambos sentidos" },
            startTime = System.currentTimeMillis(),
            observerName = observerName.trim(),
            notes = notes.trim(),
            isActive = true
        )
        return dao.startAsOnlyActive(newSession)
    }

    suspend fun finishCurrentSession(sessionId: Long) {
        val session = dao.getSessionByIdSync(sessionId) ?: return
        dao.updateSession(
            session.copy(
                isActive = false,
                endTime = System.currentTimeMillis()
            )
        )
    }

    suspend fun resumeSession(sessionId: Long) {
        dao.resumeAsOnlyActive(sessionId)
    }

    suspend fun updateSessionDetails(session: TrafficSession) {
        dao.updateSession(session)
    }

    suspend fun countVehicle(
        sessionId: Long,
        vehicleType: VehicleType,
        location: String,
        direction: String,
        note: String = ""
    ): TrafficRecord {
        val now = System.currentTimeMillis()
        val formattedDate = dateFormatter.format(Date(now))
        val record = TrafficRecord(
            sessionId = sessionId,
            vehicleCode = vehicleType.code,
            vehicleDisplayName = vehicleType.displayName,
            timestamp = now,
            dateTimeFormatted = formattedDate,
            location = location,
            direction = direction,
            notes = note
        )
        val id = dao.insertRecord(record)
        return record.copy(id = id)
    }

    suspend fun undoLastVehicle(sessionId: Long, vehicleType: VehicleType? = null): TrafficRecord? {
        val record = if (vehicleType != null) {
            dao.getLatestRecordForVehicle(sessionId, vehicleType.code)
        } else {
            dao.getLatestRecordForSession(sessionId)
        }
        if (record != null) {
            dao.deleteRecord(record)
        }
        return record
    }

    suspend fun deleteRecordById(recordId: Long) {
        dao.deleteRecordById(recordId)
    }

    suspend fun deleteSession(sessionId: Long) {
        // TrafficRecord has an ON DELETE CASCADE foreign key.
        dao.deleteSessionById(sessionId)
    }

    suspend fun clearSessionRecords(sessionId: Long) {
        dao.clearRecordsForSession(sessionId)
    }

    suspend fun getSessionWithRecordsSync(sessionId: Long): Pair<TrafficSession?, List<TrafficRecord>> {
        val session = dao.getSessionByIdSync(sessionId)
        val records = dao.getRecordsForSessionSync(sessionId)
        return Pair(session, records)
    }

    suspend fun getAllDataSync(): Pair<TrafficSession?, List<TrafficRecord>> {
        val records = dao.getAllRecordsSync()
        val active = dao.getActiveSessionSync()
        return Pair(active, records)
    }
}
