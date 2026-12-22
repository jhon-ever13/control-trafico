package com.example.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.example.data.model.VehicleType
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class YoloDetectorStatus {
    IDLE,
    LOADING,
    READY,
    ERROR,
    CLOSED
}

data class DetectionFrame(
    val vehicles: List<DetectedVehicle>,
    val sourceAspectRatio: Float
)

/** Runs model loading and inference on CameraX's analysis executor. */
class Yolo11Detector(context: Context) : ImageAnalysis.Analyzer {

    companion object {
        private const val TAG = "Yolo11Detector"
        private const val CUSTOM_MODEL_NAME = "yolo11_ayacucho.tflite"
        private const val COCO_MODEL_NAME = "yolo11n.tflite"
        private const val INPUT_SIZE = 640
        private const val NUM_PREDICTIONS = 8400
        private const val CONFIDENCE_THRESHOLD = 0.25f
        private const val IOU_THRESHOLD = 0.70f
        private const val INFERENCE_INTERVAL_MS = 350L

        private val CLASS_MAP = mapOf(
            0 to VehicleType.MOTO,
            1 to VehicleType.MOTOTAXI,
            2 to VehicleType.AUTO,
            3 to VehicleType.TAXI,
            4 to VehicleType.CAMIONETA,
            5 to VehicleType.COMBI,
            6 to VehicleType.MICROBUS,
            7 to VehicleType.CAMION
        )

        private val FALLBACK_COCO_MAP = mapOf(
            3 to VehicleType.MOTO, // motorcycle
            2 to VehicleType.AUTO, // car
            5 to VehicleType.MICROBUS, // bus
            7 to VehicleType.CAMION // truck
        )
    }

    private val appContext = context.applicationContext
    private val interpreterLock = Any()
    private var interpreter: Interpreter? = null
    private var usesCustomModel = false
    private var customChannelsFirst = true
    private val isInferring = AtomicBoolean(false)
    private var lastInferenceTime = 0L

    private val inputBuffer = ByteBuffer
        .allocateDirect(INPUT_SIZE * INPUT_SIZE * 3)
        .order(ByteOrder.nativeOrder())
    private val inputPixels = IntArray(INPUT_SIZE * INPUT_SIZE)
    private val inputQuantizedValues = ByteArray(256) { it.toByte() }
    private val modelInputBitmap = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val boxesBuffer = ByteBuffer.allocateDirect(NUM_PREDICTIONS * 4)
        .order(ByteOrder.nativeOrder())
    private val scoresBuffer = ByteBuffer.allocateDirect(NUM_PREDICTIONS)
        .order(ByteOrder.nativeOrder())
    private val classesBuffer = ByteBuffer.allocateDirect(NUM_PREDICTIONS)
        .order(ByteOrder.nativeOrder())
    private val customInputBuffer by lazy {
        ByteBuffer.allocateDirect(INPUT_SIZE * INPUT_SIZE * 3 * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
    }
    private val customOutputBuffer by lazy {
        ByteBuffer.allocateDirect((4 + CLASS_MAP.size) * NUM_PREDICTIONS * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
    }

    private var boxesScale = 1f
    private var boxesZeroPoint = 0
    private var scoresScale = 1f
    private var scoresZeroPoint = 0

    var onDetectionsReady: ((DetectionFrame) -> Unit)? = null
    var onStatusChanged: ((YoloDetectorStatus, String?) -> Unit)? = null

    @Volatile
    var isEnabled: Boolean = true

    @Volatile
    var status: YoloDetectorStatus = YoloDetectorStatus.IDLE
        private set

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val now = SystemClock.uptimeMillis()
        if (!isEnabled || now - lastInferenceTime < INFERENCE_INTERVAL_MS) {
            imageProxy.close()
            return
        }
        if (!isInferring.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        try {
            val activeInterpreter = ensureInterpreter() ?: return
            if (imageProxy.image == null) return

            lastInferenceTime = now
            val sourceBitmap = imageProxy.toBitmap()
            val uprightBitmap = rotateBitmap(sourceBitmap, imageProxy.imageInfo.rotationDegrees)
            try {
                val transform = loadLetterboxedBitmapIntoBuffer(uprightBitmap)
                synchronized(interpreterLock) {
                    if (usesCustomModel) {
                        customInputBuffer.rewind()
                        customOutputBuffer.clear()
                        activeInterpreter.run(customInputBuffer, customOutputBuffer)
                    } else {
                        inputBuffer.rewind()
                        boxesBuffer.clear()
                        scoresBuffer.clear()
                        classesBuffer.clear()
                        activeInterpreter.runForMultipleInputsOutputs(
                            arrayOf(inputBuffer),
                            mapOf(0 to boxesBuffer, 1 to scoresBuffer, 2 to classesBuffer)
                        )
                    }
                }
                if (status != YoloDetectorStatus.READY) {
                    updateStatus(YoloDetectorStatus.READY, null)
                }
                onDetectionsReady?.invoke(
                    DetectionFrame(
                        vehicles = postProcessYolo11(transform),
                        sourceAspectRatio = uprightBitmap.width.toFloat() / uprightBitmap.height.toFloat()
                    )
                )
            } finally {
                if (uprightBitmap !== sourceBitmap) uprightBitmap.recycle()
                sourceBitmap.recycle()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Inference error: ${e.message}", e)
            updateStatus(YoloDetectorStatus.ERROR, e.localizedMessage ?: "Error de inferencia")
        } finally {
            isInferring.set(false)
            imageProxy.close()
        }
    }

    private fun ensureInterpreter(): Interpreter? = synchronized(interpreterLock) {
        interpreter?.let { return@synchronized it }
        if (status == YoloDetectorStatus.ERROR || status == YoloDetectorStatus.CLOSED) {
            return@synchronized null
        }

        updateStatus(YoloDetectorStatus.LOADING, null)
        var candidateInterpreter: Interpreter? = null
        try {
            val descriptor = try {
                appContext.assets.openFd(CUSTOM_MODEL_NAME).also { usesCustomModel = true }
            } catch (_: FileNotFoundException) {
                appContext.assets.openFd(COCO_MODEL_NAME).also { usesCustomModel = false }
            }
            val modelBuffer = descriptor.use { asset ->
                FileInputStream(asset.fileDescriptor).use { input ->
                    input.channel.map(
                        FileChannel.MapMode.READ_ONLY,
                        asset.startOffset,
                        asset.declaredLength
                    )
                }
            }
            val loaded = Interpreter(
                modelBuffer,
                Interpreter.Options().apply {
                    setNumThreads(2)
                    setCancellable(true)
                }
            )
            candidateInterpreter = loaded
            if (usesCustomModel) {
                configureCustomModel(loaded)
            } else {
                configureCocoModel(loaded)
            }

            interpreter = loaded
            candidateInterpreter = null
            updateStatus(YoloDetectorStatus.READY, null)
            Log.i(TAG, if (usesCustomModel) "YOLO11 Ayacucho ready" else "YOLO11 COCO ready")
            loaded
        } catch (e: Exception) {
            candidateInterpreter?.close()
            interpreter = null
            updateStatus(YoloDetectorStatus.ERROR, e.localizedMessage ?: "No se pudo cargar YOLO11")
            Log.e(TAG, "Failed to load YOLO11 model", e)
            null
        }
    }

    private fun configureCustomModel(model: Interpreter) {
        require(model.inputTensorCount == 1 && model.outputTensorCount == 1) {
            "Exporta YOLO11 Ayacucho a LiteRT con una salida de detección sin NMS"
        }
        val input = model.getInputTensor(0)
        val output = model.getOutputTensor(0)
        customChannelsFirst = when (input.shape().toList()) {
            listOf(1, 3, INPUT_SIZE, INPUT_SIZE) -> true
            listOf(1, INPUT_SIZE, INPUT_SIZE, 3) -> false
            else -> error("YOLO11 Ayacucho requiere entrada RGB de 640 × 640")
        }
        require(input.dataType() == DataType.FLOAT32 && output.dataType() == DataType.FLOAT32) {
            "YOLO11 Ayacucho requiere entrada y salida Float32"
        }
        require(output.shape().toList() == listOf(1, 4 + CLASS_MAP.size, NUM_PREDICTIONS)) {
            "YOLO11 Ayacucho requiere 8 clases y salida [1,12,8400] sin NMS"
        }
    }

    private fun configureCocoModel(loaded: Interpreter) {
        require(loaded.outputTensorCount == 3) {
            "El modelo debe producir boxes, scores y class_idx"
        }
        val inputTensor = loaded.getInputTensor(0)
        val boxesTensor = loaded.getOutputTensor(0)
        val scoresTensor = loaded.getOutputTensor(1)
        val classesTensor = loaded.getOutputTensor(2)
        val inputShape = inputTensor.shape().toList()
        require(inputShape == listOf(1, INPUT_SIZE, INPUT_SIZE, 3)) {
            "Entrada TFLite no compatible: $inputShape"
        }
        require(inputTensor.dataType() == DataType.UINT8) {
            "Tipo de entrada TFLite no compatible: ${inputTensor.dataType()}"
        }
        require(boxesTensor.shape().toList() == listOf(1, NUM_PREDICTIONS, 4)) {
            "Salida boxes no compatible: ${boxesTensor.shape().toList()}"
        }
        require(scoresTensor.shape().toList() == listOf(1, NUM_PREDICTIONS)) {
            "Salida scores no compatible: ${scoresTensor.shape().toList()}"
        }
        require(classesTensor.shape().toList() == listOf(1, NUM_PREDICTIONS)) {
            "Salida class_idx no compatible: ${classesTensor.shape().toList()}"
        }
        require(
            boxesTensor.dataType() == DataType.UINT8 &&
                scoresTensor.dataType() == DataType.UINT8 &&
                classesTensor.dataType() == DataType.UINT8
        ) {
            "Las salidas cuantizadas del modelo deben ser UINT8"
        }

        val inputQuantization = inputTensor.quantizationParams()
        val boxesQuantization = boxesTensor.quantizationParams()
        val scoresQuantization = scoresTensor.quantizationParams()
        require(
            inputQuantization.scale > 0f &&
                boxesQuantization.scale > 0f &&
                scoresQuantization.scale > 0f
        ) { "Parámetros de cuantización incompletos" }

        boxesScale = boxesQuantization.scale
        boxesZeroPoint = boxesQuantization.zeroPoint
        scoresScale = scoresQuantization.scale
        scoresZeroPoint = scoresQuantization.zeroPoint
        for (channel in 0..255) {
            val normalized = channel / 255f
            val quantized = (normalized / inputQuantization.scale + inputQuantization.zeroPoint)
                .roundToInt()
                .coerceIn(0, 255)
            inputQuantizedValues[channel] = quantized.toByte()
        }
    }

    private fun updateStatus(newStatus: YoloDetectorStatus, message: String?) {
        if (status == newStatus && message == null) return
        status = newStatus
        onStatusChanged?.invoke(newStatus, message)
    }

    private fun rotateBitmap(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private data class LetterboxTransform(
        val sourceWidth: Int,
        val sourceHeight: Int,
        val scale: Float,
        val padX: Float,
        val padY: Float
    )

    private fun loadLetterboxedBitmapIntoBuffer(bitmap: Bitmap): LetterboxTransform {
        val scale = min(
            INPUT_SIZE.toFloat() / bitmap.width.toFloat(),
            INPUT_SIZE.toFloat() / bitmap.height.toFloat()
        )
        val scaledWidth = bitmap.width * scale
        val scaledHeight = bitmap.height * scale
        val padX = (INPUT_SIZE - scaledWidth) / 2f
        val padY = (INPUT_SIZE - scaledHeight) / 2f

        Canvas(modelInputBitmap).apply {
            drawColor(Color.rgb(114, 114, 114), PorterDuff.Mode.SRC)
            drawBitmap(
                bitmap,
                null,
                RectF(padX, padY, padX + scaledWidth, padY + scaledHeight),
                bitmapPaint
            )
        }

        modelInputBitmap.getPixels(inputPixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        if (usesCustomModel) {
            customInputBuffer.clear()
            if (customChannelsFirst) {
                for (shift in 16 downTo 0 step 8) {
                    for (pixel in inputPixels) {
                        customInputBuffer.putFloat(((pixel shr shift) and 0xFF) / 255f)
                    }
                }
            } else {
                for (pixel in inputPixels) {
                    customInputBuffer.putFloat(((pixel shr 16) and 0xFF) / 255f)
                    customInputBuffer.putFloat(((pixel shr 8) and 0xFF) / 255f)
                    customInputBuffer.putFloat((pixel and 0xFF) / 255f)
                }
            }
        } else {
            inputBuffer.clear()
            for (pixel in inputPixels) {
                inputBuffer.put(inputQuantizedValues[(pixel shr 16) and 0xFF])
                inputBuffer.put(inputQuantizedValues[(pixel shr 8) and 0xFF])
                inputBuffer.put(inputQuantizedValues[pixel and 0xFF])
            }
        }
        return LetterboxTransform(bitmap.width, bitmap.height, scale, padX, padY)
    }

    private data class Candidate(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val confidence: Float,
        val vehicleType: VehicleType
    )

    private fun postProcessYolo11(transform: LetterboxTransform): List<DetectedVehicle> {
        val candidates = mutableListOf<Candidate>()
        for (anchor in 0 until NUM_PREDICTIONS) {
            val prediction = if (usesCustomModel) readCustomPrediction(anchor) else readCocoPrediction(anchor)
            if (prediction == null) continue

            val x1 = ((prediction.x1 - transform.padX) / transform.scale / transform.sourceWidth)
                .coerceIn(0f, 1f)
            val y1 = ((prediction.y1 - transform.padY) / transform.scale / transform.sourceHeight)
                .coerceIn(0f, 1f)
            val x2 = ((prediction.x2 - transform.padX) / transform.scale / transform.sourceWidth)
                .coerceIn(0f, 1f)
            val y2 = ((prediction.y2 - transform.padY) / transform.scale / transform.sourceHeight)
                .coerceIn(0f, 1f)

            if (x2 > x1 && y2 > y1) {
                candidates += prediction.copy(x1 = x1, y1 = y1, x2 = x2, y2 = y2)
            }
        }

        return applyNms(candidates).mapIndexed { index, candidate ->
            DetectedVehicle(
                id = index + 1,
                vehicleType = candidate.vehicleType,
                boundingBox = Rect(candidate.x1, candidate.y1, candidate.x2, candidate.y2),
                centroid = Offset(
                    (candidate.x1 + candidate.x2) / 2f,
                    (candidate.y1 + candidate.y2) / 2f
                ),
                confidence = candidate.confidence
            )
        }
    }

    private fun readCustomPrediction(anchor: Int): Candidate? {
        var bestScore = CONFIDENCE_THRESHOLD
        var bestClassId = -1
        for (classId in 0 until CLASS_MAP.size) {
            val score = customValue(4 + classId, anchor)
            if (score > bestScore) {
                bestScore = score
                bestClassId = classId
            }
        }
        val type = CLASS_MAP[bestClassId] ?: return null
        // Ultralytics exports normalized center coordinates, width and height.
        val centerX = customValue(0, anchor) * INPUT_SIZE
        val centerY = customValue(1, anchor) * INPUT_SIZE
        val halfWidth = customValue(2, anchor) * INPUT_SIZE / 2f
        val halfHeight = customValue(3, anchor) * INPUT_SIZE / 2f
        return Candidate(
            centerX - halfWidth, centerY - halfHeight,
            centerX + halfWidth, centerY + halfHeight,
            bestScore, type
        )
    }

    private fun customValue(channel: Int, anchor: Int): Float =
        customOutputBuffer.getFloat((channel * NUM_PREDICTIONS + anchor) * Float.SIZE_BYTES)

    private fun readCocoPrediction(anchor: Int): Candidate? {
        val classId = classesBuffer.get(anchor).toInt() and 0xFF
        val type = FALLBACK_COCO_MAP[classId] ?: return null
        val score = dequantize(scoresBuffer.get(anchor), scoresScale, scoresZeroPoint)
        if (score < CONFIDENCE_THRESHOLD) return null

        // Qualcomm AI Hub exports XYXY box coordinates in model pixels.
        val offset = anchor * 4
        return Candidate(
            dequantize(boxesBuffer.get(offset), boxesScale, boxesZeroPoint),
            dequantize(boxesBuffer.get(offset + 1), boxesScale, boxesZeroPoint),
            dequantize(boxesBuffer.get(offset + 2), boxesScale, boxesZeroPoint),
            dequantize(boxesBuffer.get(offset + 3), boxesScale, boxesZeroPoint),
            score,
            type
        )
    }

    private fun applyNms(candidates: List<Candidate>): List<Candidate> {
        val selected = mutableListOf<Candidate>()
        for (candidate in candidates.sortedByDescending { it.confidence }) {
            val overlapsSameClass = selected.any { chosen ->
                chosen.vehicleType == candidate.vehicleType && computeIoU(candidate, chosen) > IOU_THRESHOLD
            }
            if (!overlapsSameClass) {
                selected += candidate
                if (selected.size >= 12) break
            }
        }
        return selected
    }

    private fun computeIoU(a: Candidate, b: Candidate): Float {
        val x1 = max(a.x1, b.x1)
        val y1 = max(a.y1, b.y1)
        val x2 = min(a.x2, b.x2)
        val y2 = min(a.y2, b.y2)
        val intersection = max(0f, x2 - x1) * max(0f, y2 - y1)
        val areaA = (a.x2 - a.x1) * (a.y2 - a.y1)
        val areaB = (b.x2 - b.x1) * (b.y2 - b.y1)
        val union = areaA + areaB - intersection
        return if (union > 0f) intersection / union else 0f
    }

    fun close() {
        isEnabled = false
        synchronized(interpreterLock) {
            try {
                interpreter?.close()
                interpreter = null
                if (!modelInputBitmap.isRecycled) modelInputBitmap.recycle()
                updateStatus(YoloDetectorStatus.CLOSED, null)
            } catch (e: Exception) {
                Log.w(TAG, "Error closing interpreter: ${e.message}")
            }
        }
    }

    private fun dequantize(value: Byte, scale: Float, zeroPoint: Int): Float =
        ((value.toInt() and 0xFF) - zeroPoint) * scale
}
