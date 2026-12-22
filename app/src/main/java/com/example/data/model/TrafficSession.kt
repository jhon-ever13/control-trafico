package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "traffic_sessions")
data class TrafficSession(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val locationName: String,
    val direction: String = "Ambos sentidos",
    val startTime: Long = System.currentTimeMillis(),
    val endTime: Long? = null,
    val observerName: String = "",
    val notes: String = "",
    val isActive: Boolean = true
)
