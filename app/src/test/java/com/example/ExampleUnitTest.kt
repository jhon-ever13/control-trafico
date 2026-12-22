package com.example

import com.example.data.model.TrafficRecord
import com.example.data.model.TrafficSession
import com.example.data.model.VehicleType
import com.example.util.CsvExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun testVehicleTypeResolution() {
    assertEquals(VehicleType.MOTO, VehicleType.fromCode("MOTO"))
    assertEquals(VehicleType.TAXI, VehicleType.fromCode("taxi"))
    assertEquals(VehicleType.COMBI, VehicleType.fromCode("CUSTER"))
    assertEquals(VehicleType.MICROBUS, VehicleType.fromCode("BUS"))
    assertEquals(VehicleType.MOTOTAXI, VehicleType.fromCode("mototaxi"))
  }

  @Test
  fun testCsvContentGeneration() {
    val session = TrafficSession(
      id = 1L,
      locationName = "Av. Javier Prado con Arequipa",
      direction = "Norte a Sur",
      startTime = 1700000000000L,
      observerName = "Juan Perez"
    )

    val records = listOf(
      TrafficRecord(
        id = 1L,
        sessionId = 1L,
        vehicleCode = VehicleType.MOTO.code,
        vehicleDisplayName = VehicleType.MOTO.displayName,
        timestamp = 1700000010000L,
        dateTimeFormatted = "2026-09-22 10:00:10",
        location = session.locationName,
        direction = session.direction
      ),
      TrafficRecord(
        id = 2L,
        sessionId = 1L,
        vehicleCode = VehicleType.TAXI.code,
        vehicleDisplayName = VehicleType.TAXI.displayName,
        timestamp = 1700000020000L,
        dateTimeFormatted = "2026-09-22 10:00:20",
        location = session.locationName,
        direction = session.direction
      ),
      TrafficRecord(
        id = 3L,
        sessionId = 1L,
        vehicleCode = "CUSTER",
        vehicleDisplayName = "Cúster",
        timestamp = 1700000030000L,
        dateTimeFormatted = "2026-09-22 10:00:30",
        location = session.locationName,
        direction = session.direction
      ),
      TrafficRecord(
        id = 4L,
        sessionId = 1L,
        vehicleCode = "BUS",
        vehicleDisplayName = "Bus",
        timestamp = 1700000040000L,
        dateTimeFormatted = "2026-09-22 10:00:40",
        location = session.locationName,
        direction = session.direction
      )
    )

    val csv = CsvExporter.buildCsvContent(session, records)

    // Verify UTF-8 BOM
    assertTrue(csv.startsWith("\uFEFF"))

    // Verify session metadata
    assertTrue(csv.contains("Av. Javier Prado con Arequipa"))
    assertTrue(csv.contains("Norte a Sur"))
    assertTrue(csv.contains("Juan Perez"))

    val lines = csv.lineSequence().toList()
    val summary = lines.indexOf("RESUMEN DE CONTEO VEHICULAR")
    assertEquals(
      listOf(
        "Tipo de Vehículo,Código,Total Contado,Porcentaje",
        "\"Moto\",MOTO,1,25.0%",
        "\"Mototaxi\",MOTOTAXI,0,0.0%",
        "\"Auto\",AUTO,0,0.0%",
        "\"Taxi\",TAXI,1,25.0%",
        "\"Camioneta\",CAMIONETA,0,0.0%",
        "\"Combi\",COMBI,1,25.0%",
        "\"Microbús\",MICROBUS,1,25.0%",
        "\"Camión\",CAMION,0,0.0%",
        "TOTAL VEHÍCULOS,,4,100.0%"
      ),
      lines.drop(summary + 1).take(10)
    )
    val detail = lines.indexOf("REGISTRO DETALLADO DE VEHÍCULOS")
    assertEquals(
      "ID,Nro,Fecha y Hora,Timestamp_ms,Tipo Vehículo,Código,Punto Control,Sentido,Notas",
      lines[detail + 1]
    )
    assertEquals(
      listOf("\"Moto\",MOTO", "\"Taxi\",TAXI", "\"Combi\",COMBI", "\"Microbús\",MICROBUS"),
      lines.drop(detail + 2).take(4).map { it.split(',').subList(4, 6).joinToString(",") }
    )
  }

  @Test
  fun testTrafficVisionTrackerCrossing() {
    val countedVehicles = mutableListOf<VehicleType>()
    val tracker = com.example.camera.TrafficVisionTracker { vehicle ->
      countedVehicles.add(vehicle)
    }

    tracker.lineY = 0.50f
    tracker.direction = com.example.camera.DetectionDirection.TOP_TO_BOTTOM

    // Frame 1: Vehicle above line
    val box1 = androidx.compose.ui.geometry.Rect(0.4f, 0.40f, 0.6f, 0.48f)
    val v1 = com.example.camera.DetectedVehicle(
      id = 101,
      vehicleType = VehicleType.MOTOTAXI,
      boundingBox = box1,
      centroid = androidx.compose.ui.geometry.Offset(0.5f, 0.44f),
      confidence = 0.95f
    )
    tracker.processDetections(listOf(v1))
    assertEquals(0, countedVehicles.size)

    // Frame 2: Vehicle crosses below line (from 0.44 to 0.54)
    val box2 = androidx.compose.ui.geometry.Rect(0.4f, 0.50f, 0.6f, 0.58f)
    val v2 = com.example.camera.DetectedVehicle(
      id = 101,
      vehicleType = VehicleType.MOTOTAXI,
      boundingBox = box2,
      centroid = androidx.compose.ui.geometry.Offset(0.5f, 0.54f),
      confidence = 0.95f
    )
    tracker.processDetections(listOf(v2))

    // Must have counted 1 mototaxi
    assertEquals(1, countedVehicles.size)
    assertEquals(VehicleType.MOTOTAXI, countedVehicles[0])

    // Frame 3: Vehicle moves further down (should not count again)
    val box3 = androidx.compose.ui.geometry.Rect(0.4f, 0.60f, 0.6f, 0.68f)
    val v3 = com.example.camera.DetectedVehicle(
      id = 101,
      vehicleType = VehicleType.MOTOTAXI,
      boundingBox = box3,
      centroid = androidx.compose.ui.geometry.Offset(0.5f, 0.64f),
      confidence = 0.95f
    )
    tracker.processDetections(listOf(v3))
    assertEquals(1, countedVehicles.size)
  }

  @Test
  fun trackerKeepsIdentityAcrossOneMissingFrame() {
    val countedVehicles = mutableListOf<VehicleType>()
    val tracker = com.example.camera.TrafficVisionTracker { countedVehicles.add(it) }.apply {
      lineY = 0.50f
      direction = com.example.camera.DetectionDirection.TOP_TO_BOTTOM
    }

    tracker.processDetections(
      listOf(
        com.example.camera.DetectedVehicle(
          id = 1,
          vehicleType = VehicleType.AUTO,
          boundingBox = androidx.compose.ui.geometry.Rect(0.35f, 0.38f, 0.55f, 0.48f),
          centroid = androidx.compose.ui.geometry.Offset(0.45f, 0.44f),
          confidence = 0.90f
        )
      )
    )
    tracker.processDetections(emptyList())
    tracker.processDetections(
      listOf(
        com.example.camera.DetectedVehicle(
          id = 2,
          vehicleType = VehicleType.AUTO,
          boundingBox = androidx.compose.ui.geometry.Rect(0.35f, 0.50f, 0.55f, 0.60f),
          centroid = androidx.compose.ui.geometry.Offset(0.45f, 0.55f),
          confidence = 0.91f
        )
      )
    )

    assertEquals(listOf(VehicleType.AUTO), countedVehicles)
  }

  @Test
  fun trackerAssignsDifferentTracksToNearbyVehicles() {
    val tracker = com.example.camera.TrafficVisionTracker { }
    tracker.processDetections(
      listOf(
        com.example.camera.DetectedVehicle(
          id = 1,
          vehicleType = VehicleType.MOTO,
          boundingBox = androidx.compose.ui.geometry.Rect(0.20f, 0.20f, 0.30f, 0.35f),
          centroid = androidx.compose.ui.geometry.Offset(0.25f, 0.275f),
          confidence = 0.92f
        ),
        com.example.camera.DetectedVehicle(
          id = 2,
          vehicleType = VehicleType.MOTO,
          boundingBox = androidx.compose.ui.geometry.Rect(0.31f, 0.20f, 0.41f, 0.35f),
          centroid = androidx.compose.ui.geometry.Offset(0.36f, 0.275f),
          confidence = 0.90f
        )
      )
    )

    assertEquals(2, tracker.detectedVehicles.value.size)
    assertEquals(2, tracker.detectedVehicles.value.map { it.id }.distinct().size)
  }
}
