package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.example.data.model.TrafficRecord
import com.example.data.model.TrafficSession
import com.example.data.model.VehicleType
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CsvExporter {
    private const val TAG = "CsvExporter"

    fun generateFileName(session: TrafficSession?): String {
        val fileDateFormatter = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
        val cleanLocation = session?.locationName
            ?.replace("[^a-zA-Z0-9]".toRegex(), "_")
            ?.take(20)
            ?.trim('_')
            ?: "aforo"
        val timestamp = fileDateFormatter.format(Date(session?.startTime ?: System.currentTimeMillis()))
        return "trafico_${cleanLocation}_$timestamp.csv"
    }

    /**
     * Generates a complete, standard CSV document with UTF-8 BOM,
     * session metadata, vehicle count summary, and detailed individual event records.
     */
    fun buildCsvContent(
        session: TrafficSession?,
        records: List<TrafficRecord>
    ): String {
        val displayDateFormatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val sb = StringBuilder()
        // Add UTF-8 Byte Order Mark for Excel compatibility
        sb.append('\uFEFF')

        // Header Metadata
        sb.appendLine("REPORTE DE CONTROL Y AFORO DE TRÁFICO URBANO")
        sb.appendLine("Generado el,${displayDateFormatter.format(Date())}")
        if (session != null) {
            sb.appendLine("Punto de Control,\"${escapeCsv(session.locationName)}\"")
            sb.appendLine("Sentido de Tráfico,\"${escapeCsv(session.direction)}\"")
            sb.appendLine("Inicio,\"${displayDateFormatter.format(Date(session.startTime))}\"")
            val endStr = if (session.endTime != null) displayDateFormatter.format(Date(session.endTime)) else "En curso"
            sb.appendLine("Fin,\"$endStr\"")
            if (session.observerName.isNotBlank()) {
                sb.appendLine("Inspector / Aforador,\"${escapeCsv(session.observerName)}\"")
            }
            if (session.notes.isNotBlank()) {
                sb.appendLine("Notas de Sesión,\"${escapeCsv(session.notes)}\"")
            }
        } else {
            sb.appendLine("Alcance,Todos los registros históricos")
        }
        sb.appendLine()

        // Summary Breakdown
        val countsByType = records.groupingBy { VehicleType.fromCode(it.vehicleCode) }.eachCount()
        val total = records.size

        sb.appendLine("RESUMEN DE CONTEO VEHICULAR")
        sb.appendLine("Tipo de Vehículo,Código,Total Contado,Porcentaje")
        VehicleType.entries.forEach { vType ->
            val count = countsByType[vType] ?: 0
            val pct = if (total > 0) String.format(Locale.US, "%.1f%%", (count * 100.0) / total) else "0.0%"
            sb.appendLine("\"${escapeCsv(vType.displayName)}\",${vType.code},$count,$pct")
        }
        val totalPercentage = if (total > 0) "100.0%" else "0.0%"
        sb.appendLine("TOTAL VEHÍCULOS,,$total,$totalPercentage")
        sb.appendLine()

        // Detailed event records
        sb.appendLine("REGISTRO DETALLADO DE VEHÍCULOS")
        sb.appendLine("ID,Nro,Fecha y Hora,Timestamp_ms,Tipo Vehículo,Código,Punto Control,Sentido,Notas")

        records.forEachIndexed { index, record ->
            val rowNum = index + 1
            val vehicleType = VehicleType.fromCode(record.vehicleCode)
            sb.appendLine(
                listOf(
                    record.id.toString(),
                    rowNum.toString(),
                    "\"${escapeCsv(record.dateTimeFormatted)}\"",
                    record.timestamp.toString(),
                    "\"${escapeCsv(vehicleType.displayName)}\"",
                    vehicleType.code,
                    "\"${escapeCsv(record.location)}\"",
                    "\"${escapeCsv(record.direction)}\"",
                    "\"${escapeCsv(record.notes)}\""
                ).joinToString(",")
            )
        }

        return sb.toString()
    }

    /**
     * Writes CSV string to the given content URI (from CreateDocument launcher).
     */
    fun writeCsvToUri(context: Context, uri: Uri, content: String): Boolean {
        return try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { outputStream ->
                outputStream.write(content.toByteArray(Charsets.UTF_8))
                outputStream.flush()
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo escribir el CSV", e)
            false
        }
    }

    /**
     * Saves CSV into application cache folder and returns a FileProvider Uri
     * ready for sharing or intent launching.
     */
    fun saveCsvToCache(context: Context, filename: String, content: String): Uri? {
        return try {
            val cacheDir = File(context.cacheDir, "traffic_reports")
            if (!cacheDir.exists()) {
                cacheDir.mkdirs()
            }
            val file = File(cacheDir, filename)
            FileOutputStream(file).use { fos ->
                fos.write(content.toByteArray(Charsets.UTF_8))
                fos.flush()
            }
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo preparar el CSV para compartir", e)
            null
        }
    }

    /**
     * Opens system share chooser with the CSV file.
     */
    fun shareCsvFile(context: Context, fileUri: Uri, title: String = "Compartir reporte de tráfico") {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, fileUri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, "Adjunto reporte de aforo y control de tráfico vehicular en formato CSV.")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun escapeCsv(value: String): String {
        return value.replace("\"", "\"\"").replace("\n", " ").replace("\r", " ")
    }
}
