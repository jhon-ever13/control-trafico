package com.example.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.TrafficRecord
import com.example.data.model.TrafficSession
import kotlinx.coroutines.flow.Flow

@Dao
interface TrafficDao {

    @Query("SELECT * FROM traffic_sessions ORDER BY startTime DESC")
    fun getAllSessions(): Flow<List<TrafficSession>>

    @Query("SELECT * FROM traffic_sessions WHERE isActive = 1 ORDER BY id DESC LIMIT 1")
    fun getActiveSession(): Flow<TrafficSession?>

    @Query("SELECT * FROM traffic_sessions WHERE isActive = 1 ORDER BY id DESC LIMIT 1")
    suspend fun getActiveSessionSync(): TrafficSession?

    @Query("SELECT * FROM traffic_sessions WHERE id = :sessionId LIMIT 1")
    fun getSessionById(sessionId: Long): Flow<TrafficSession?>

    @Query("SELECT * FROM traffic_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionByIdSync(sessionId: Long): TrafficSession?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: TrafficSession): Long

    @Update
    suspend fun updateSession(session: TrafficSession)

    @Query("UPDATE traffic_sessions SET isActive = 0, endTime = COALESCE(endTime, :endedAt) WHERE isActive = 1")
    suspend fun deactivateActiveSessions(endedAt: Long)

    @Transaction
    suspend fun ensureActiveSession(defaultSession: TrafficSession): TrafficSession {
        val existing = getActiveSessionSync()
        if (existing != null) return existing
        val id = insertSession(defaultSession)
        return defaultSession.copy(id = id)
    }

    @Transaction
    suspend fun startAsOnlyActive(session: TrafficSession): TrafficSession {
        deactivateActiveSessions(System.currentTimeMillis())
        val id = insertSession(session.copy(isActive = true, endTime = null))
        return session.copy(id = id, isActive = true, endTime = null)
    }

    @Transaction
    suspend fun resumeAsOnlyActive(sessionId: Long): Boolean {
        val target = getSessionByIdSync(sessionId) ?: return false
        deactivateActiveSessions(System.currentTimeMillis())
        updateSession(target.copy(isActive = true, endTime = null))
        return true
    }

    @Delete
    suspend fun deleteSession(session: TrafficSession)

    @Query("DELETE FROM traffic_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: Long)

    @Query("SELECT * FROM traffic_records ORDER BY timestamp DESC")
    fun getAllRecords(): Flow<List<TrafficRecord>>

    @Query("SELECT * FROM traffic_records ORDER BY timestamp DESC")
    suspend fun getAllRecordsSync(): List<TrafficRecord>

    @Query("SELECT * FROM traffic_records WHERE sessionId = :sessionId ORDER BY timestamp DESC")
    fun getRecordsForSession(sessionId: Long): Flow<List<TrafficRecord>>

    @Query("SELECT * FROM traffic_records WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getRecordsForSessionSync(sessionId: Long): List<TrafficRecord>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: TrafficRecord): Long

    @Delete
    suspend fun deleteRecord(record: TrafficRecord)

    @Query("DELETE FROM traffic_records WHERE id = :id")
    suspend fun deleteRecordById(id: Long)

    @Query("SELECT * FROM traffic_records WHERE sessionId = :sessionId ORDER BY id DESC LIMIT 1")
    suspend fun getLatestRecordForSession(sessionId: Long): TrafficRecord?

    @Query("SELECT * FROM traffic_records WHERE sessionId = :sessionId AND vehicleCode = :vehicleCode ORDER BY id DESC LIMIT 1")
    suspend fun getLatestRecordForVehicle(sessionId: Long, vehicleCode: String): TrafficRecord?

    @Query("DELETE FROM traffic_records WHERE sessionId = :sessionId")
    suspend fun clearRecordsForSession(sessionId: Long)

    @Query("DELETE FROM traffic_records")
    suspend fun clearAllRecords()
}
