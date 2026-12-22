package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.camera.DetectedVehicle
import com.example.camera.DetectionDirection
import kotlin.math.max

@Composable
fun CameraOverlay(
    lineY: Float,
    direction: DetectionDirection,
    isLineFlashing: Boolean,
    lastDetectedText: String?,
    detectedVehicles: List<DetectedVehicle> = emptyList(),
    showYoloBoxes: Boolean = true,
    sourceAspectRatio: Float = 3f / 4f,
    mirrorHorizontally: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasWidth = size.width
            val canvasHeight = size.height
            // PreviewView uses FILL_CENTER, so reproduce its center-crop transform
            // when projecting normalized detector coordinates onto this Canvas.
            val safeAspectRatio = sourceAspectRatio.coerceAtLeast(0.01f)
            val previewScale = max(canvasWidth / safeAspectRatio, canvasHeight)
            val displayedWidth = safeAspectRatio * previewScale
            val displayedHeight = previewScale
            val offsetX = (canvasWidth - displayedWidth) / 2f
            val offsetY = (canvasHeight - displayedHeight) / 2f
            val linePixelY = offsetY + lineY * displayedHeight

            // 1. Draw YOLO11 detected vehicle bounding boxes with class tags
            if (showYoloBoxes) {
                for (vehicle in detectedVehicles) {
                    val box = vehicle.boundingBox
                    val normalizedLeft = if (mirrorHorizontally) 1f - box.right else box.left
                    val normalizedRight = if (mirrorHorizontally) 1f - box.left else box.right
                    val left = offsetX + normalizedLeft * displayedWidth
                    val top = offsetY + box.top * displayedHeight
                    val width = (normalizedRight - normalizedLeft) * displayedWidth
                    val height = (box.bottom - box.top) * displayedHeight

                    val boxColor = Color(vehicle.vehicleType.colorHex)

                    // Draw bounding box
                    drawRect(
                        color = boxColor,
                        topLeft = Offset(left, top),
                        size = Size(width, height),
                        style = Stroke(width = 2.dp.toPx())
                    )

                    // Draw class label badge background & text
                    val labelText = "${vehicle.vehicleType.displayName} ${(vehicle.confidence * 100).toInt()}%"
                    val labelPaint = android.graphics.Paint().apply {
                        color = android.graphics.Color.WHITE
                        textSize = 10.dp.toPx()
                        isFakeBoldText = true
                    }
                    val badgeWidth = labelPaint.measureText(labelText) + 12f
                    val badgeHeight = 16.dp.toPx()

                    drawRect(
                        color = boxColor.copy(alpha = 0.85f),
                        topLeft = Offset(left, maxOf(0f, top - badgeHeight)),
                        size = Size(badgeWidth, badgeHeight)
                    )

                    drawContext.canvas.nativeCanvas.drawText(
                        labelText,
                        left + 6f,
                        maxOf(0f, top - badgeHeight) + 12.dp.toPx(),
                        labelPaint
                    )
                }
            }

            // 2. Draw Virtual Counting Line
            val lineColor = if (isLineFlashing) Color(0xFF00E676) else Color(0xFF00E5FF)

            drawLine(
                color = lineColor,
                start = Offset(0f, linePixelY),
                end = Offset(canvasWidth, linePixelY),
                strokeWidth = if (isLineFlashing) 3.5.dp.toPx() else 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(24f, 14f), 0f)
            )

            // Center target bullseye on the counting line
            drawCircle(
                color = lineColor,
                radius = 5.dp.toPx(),
                center = Offset(canvasWidth / 2, linePixelY)
            )
            drawCircle(
                color = Color.White,
                radius = 2.dp.toPx(),
                center = Offset(canvasWidth / 2, linePixelY)
            )

            // Text indicator for line of counting
            val dirSymbol = when (direction) {
                DetectionDirection.TOP_TO_BOTTOM -> "LÍNEA DE AFORO  ▼ Flujo hacia abajo"
                DetectionDirection.BOTTOM_TO_TOP -> "LÍNEA DE AFORO  ▲ Flujo hacia arriba"
                DetectionDirection.BIDIRECTIONAL -> "LÍNEA DE AFORO  ▲▼ Ambos sentidos"
            }

            val textPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.WHITE
                textSize = 12.dp.toPx()
                isFakeBoldText = true
                setShadowLayer(4f, 1f, 1f, android.graphics.Color.BLACK)
            }

            drawContext.canvas.nativeCanvas.drawText(
                dirSymbol,
                24.dp.toPx(),
                linePixelY - 8.dp.toPx(),
                textPaint
            )
        }

        // Animated toast confirming the registered vehicle count
        AnimatedVisibility(
            visible = isLineFlashing && lastDetectedText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 110.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xEE00E676),
                shadowElevation = 6.dp
            ) {
                Text(
                    text = lastDetectedText ?: "",
                    color = Color(0xFF064E3B),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                )
            }
        }
    }
}
