package com.example.camera

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.example.data.model.VehicleType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.random.Random

enum class DetectionDirection {
    TOP_TO_BOTTOM, // Norte a Sur / Bajando
    BOTTOM_TO_TOP, // Sur a Norte / Subiendo
    BIDIRECTIONAL  // Ambos sentidos
}

class TrafficVisionTracker(
    private val onVehicleCounted: (VehicleType) -> Unit
) {
    private val _detectedVehicles = MutableStateFlow<List<DetectedVehicle>>(emptyList())
    val detectedVehicles = _detectedVehicles.asStateFlow()

    private val _lastCrossedVehicle = MutableStateFlow<VehicleType?>(null)
    val lastCrossedVehicle = _lastCrossedVehicle.asStateFlow()

    var lineY: Float = 0.52f // Normalized Y position of counting line (0.1 to 0.9)
    var direction: DetectionDirection = DetectionDirection.TOP_TO_BOTTOM
    var isDetectionActive: Boolean = true

    private var nextTrackId = 1
    private val activeTrackMap = mutableMapOf<Int, DetectedVehicle>()
    private val maxMissingTimeMs = 1_200L
    private val matchingDistance = 0.18f

    /**
     * Updates tracked vehicles and tests for virtual line crossing.
     */
    fun processDetections(rawDetections: List<DetectedVehicle>) {
        if (!isDetectionActive) return

        val updatedMap = mutableMapOf<Int, DetectedVehicle>()
        val matchedTrackIds = mutableSetOf<Int>()
        val currentTime = System.currentTimeMillis()

        rawDetections.forEach { raw ->
            // Associate each existing track at most once. Keeping assignment one-to-one
            // prevents two nearby detections from overwriting each other.
            val matchedId = activeTrackMap.entries
                .asSequence()
                .filter { (id, existing) ->
                    id !in matchedTrackIds &&
                        existing.vehicleType == raw.vehicleType &&
                        currentTime - existing.lastSeenTimestamp <= maxMissingTimeMs
                }
                .map { (id, existing) ->
                    id to (abs(existing.centroid.y - raw.centroid.y) +
                        abs(existing.centroid.x - raw.centroid.x))
                }
                .filter { (_, distance) -> distance < matchingDistance }
                .minByOrNull { (_, distance) -> distance }
                ?.first
                ?: nextTrackId++

            matchedTrackIds += matchedId

            val previousTrack = activeTrackMap[matchedId]
            val velocityY = if (previousTrack != null) raw.centroid.y - previousTrack.centroid.y else 0f
            var isCounted = previousTrack?.isCounted ?: false

            // Check line crossing
            if (previousTrack != null && !isCounted) {
                val prevY = previousTrack.centroid.y
                val currY = raw.centroid.y

                val crossedDownwards = prevY < lineY && currY >= lineY
                val crossedUpwards = prevY > lineY && currY <= lineY

                val shouldCount = when (direction) {
                    DetectionDirection.TOP_TO_BOTTOM -> crossedDownwards
                    DetectionDirection.BOTTOM_TO_TOP -> crossedUpwards
                    DetectionDirection.BIDIRECTIONAL -> crossedDownwards || crossedUpwards
                }

                if (shouldCount) {
                    isCounted = true
                    _lastCrossedVehicle.value = raw.vehicleType
                    onVehicleCounted(raw.vehicleType)
                }
            }

            val updatedTrack = raw.copy(
                id = matchedId,
                velocityY = velocityY,
                isCounted = isCounted,
                firstSeenTimestamp = previousTrack?.firstSeenTimestamp ?: currentTime,
                lastSeenTimestamp = currentTime
            )
            updatedMap[matchedId] = updatedTrack
        }

        // Keep briefly missing tracks so a single dropped detector frame does not create
        // a new identity and cause missed or duplicate counts.
        activeTrackMap.forEach { (id, existing) ->
            if (id !in matchedTrackIds && currentTime - existing.lastSeenTimestamp <= maxMissingTimeMs) {
                updatedMap[id] = existing
            }
        }

        activeTrackMap.clear()
        activeTrackMap.putAll(updatedMap)
        _detectedVehicles.value = activeTrackMap.values.toList()
    }

    /**
     * Advance simulation of realistic vehicles across the screen for testing and calibration.
     */
    fun stepSimulation() {
        if (!isDetectionActive) return

        val currentList = activeTrackMap.values.toMutableList()
        val updatedList = mutableListOf<DetectedVehicle>()

        // Move existing simulated vehicles
        currentList.forEach { v ->
            val newY = v.centroid.y + (v.velocityY.takeIf { it != 0f } ?: 0.025f)
            if (newY in 0.05f..0.95f) {
                val width = v.boundingBox.width
                val height = v.boundingBox.height
                val newBox = Rect(
                    left = v.centroid.x - width / 2,
                    top = newY - height / 2,
                    right = v.centroid.x + width / 2,
                    bottom = newY + height / 2
                )
                updatedList.add(
                    v.copy(
                        centroid = Offset(v.centroid.x, newY),
                        boundingBox = newBox,
                        lastSeenTimestamp = System.currentTimeMillis()
                    )
                )
            }
        }

        // Randomly spawn a new vehicle if fewer than 3 active
        if (updatedList.size < 2 && Random.nextFloat() < 0.12f) {
            val type = VehicleType.entries.random()
            val startY = if (direction == DetectionDirection.BOTTOM_TO_TOP) 0.88f else 0.12f
            val speed = if (direction == DetectionDirection.BOTTOM_TO_TOP) -0.022f else 0.022f
            val startX = Random.nextFloat() * 0.5f + 0.25f
            val (w, h) = when (type) {
                VehicleType.MOTO -> Pair(0.16f, 0.18f)
                VehicleType.AUTO, VehicleType.TAXI -> Pair(0.24f, 0.22f)
                VehicleType.CAMIONETA, VehicleType.COMBI -> Pair(0.26f, 0.24f)
                VehicleType.MICROBUS -> Pair(0.28f, 0.28f)
                VehicleType.CAMION -> Pair(0.30f, 0.28f)
                VehicleType.MOTOTAXI -> Pair(0.20f, 0.20f)
            }
            val box = Rect(startX - w / 2, startY - h / 2, startX + w / 2, startY + h / 2)
            val newVehicle = DetectedVehicle(
                id = nextTrackId++,
                vehicleType = type,
                boundingBox = box,
                centroid = Offset(startX, startY),
                confidence = 0.88f + Random.nextFloat() * 0.10f,
                velocityY = speed,
                isCounted = false
            )
            updatedList.add(newVehicle)
        }

        processDetections(updatedList)
    }

    fun clear() {
        activeTrackMap.clear()
        _detectedVehicles.value = emptyList()
        _lastCrossedVehicle.value = null
    }
}
