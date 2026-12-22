package com.example.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "traffic_records",
    foreignKeys = [
        ForeignKey(
            entity = TrafficSession::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("sessionId"),
        Index("timestamp")
    ]
)
data class TrafficRecord(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val sessionId: Long,
    val vehicleCode: String,
    val vehicleDisplayName: String,
    val timestamp: Long = System.currentTimeMillis(),
    val dateTimeFormatted: String,
    val location: String,
    val direction: String,
    val notes: String = ""
)
