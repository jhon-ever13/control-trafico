package com.example.camera

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.example.data.model.VehicleType

data class DetectedVehicle(
    val id: Int,
    val vehicleType: VehicleType,
    val boundingBox: Rect, // Normalized 0..1 coordinates
    val centroid: Offset,  // Normalized 0..1
    val confidence: Float,
    val velocityY: Float = 0f,
    val isCounted: Boolean = false,
    val firstSeenTimestamp: Long = System.currentTimeMillis(),
    val lastSeenTimestamp: Long = System.currentTimeMillis()
)
