package com.example.ui.components

import android.util.Log
import android.util.Size
import android.view.ViewGroup
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.camera.DetectionFrame
import com.example.camera.Yolo11Detector
import com.example.camera.YoloDetectorStatus
import java.util.concurrent.Executors

@Composable
fun CameraViewfinder(
    isFrontCamera: Boolean,
    isTorchEnabled: Boolean,
    isYoloEnabled: Boolean,
    onYoloDetections: (DetectionFrame) -> Unit,
    onDetectorStatusChanged: (YoloDetectorStatus, String?) -> Unit,
    modifier: Modifier = Modifier,
    onCameraReady: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val cameraProviderFuture = remember(context) { ProcessCameraProvider.getInstance(context) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val yoloDetector = remember(context) { Yolo11Detector(context) }
    val previewView = remember(context) {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    val currentOnDetections by rememberUpdatedState(onYoloDetections)
    val currentOnStatusChanged by rememberUpdatedState(onDetectorStatusChanged)
    val currentOnCameraReady by rememberUpdatedState(onCameraReady)
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeCamera by remember { mutableStateOf<Camera?>(null) }

    DisposableEffect(yoloDetector) {
        yoloDetector.onDetectionsReady = { frame ->
            mainExecutor.execute { currentOnDetections(frame) }
        }
        yoloDetector.onStatusChanged = { status, message ->
            mainExecutor.execute { currentOnStatusChanged(status, message) }
        }
        onDispose {
            yoloDetector.onDetectionsReady = null
            yoloDetector.onStatusChanged = null
            cameraExecutor.shutdown()
            yoloDetector.close()
        }
    }

    LaunchedEffect(isYoloEnabled) {
        yoloDetector.isEnabled = isYoloEnabled
    }

    // Bind only when the lifecycle, selected lens, or analysis mode changes. A normal
    // Compose recomposition no longer tears down the camera preview.
    DisposableEffect(lifecycleOwner, isFrontCamera, isYoloEnabled, previewView) {
        var disposed = false
        var provider: ProcessCameraProvider? = null
        var boundPreview: Preview? = null
        var boundAnalysis: ImageAnalysis? = null

        cameraProviderFuture.addListener({
            if (disposed) return@addListener
            try {
                val cameraProvider = cameraProviderFuture.get()
                provider = cameraProvider
                val preferred = if (isFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                val fallback = if (isFrontCamera) {
                    CameraSelector.DEFAULT_BACK_CAMERA
                } else {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                }
                val selector = when {
                    cameraProvider.hasCamera(preferred) -> preferred
                    cameraProvider.hasCamera(fallback) -> fallback
                    else -> error("Este dispositivo no tiene una cámara disponible")
                }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = if (isYoloEnabled) {
                    ImageAnalysis.Builder()
                        .setResolutionSelector(
                            ResolutionSelector.Builder()
                                .setResolutionStrategy(
                                    ResolutionStrategy(
                                        Size(640, 640),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                    )
                                )
                                .build()
                        )
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build()
                        .also { it.setAnalyzer(cameraExecutor, yoloDetector) }
                } else {
                    null
                }

                if (disposed) return@addListener
                val camera = if (analysis != null) {
                    cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                } else {
                    cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview)
                }
                boundPreview = preview
                boundAnalysis = analysis
                activeCamera = camera
                errorMessage = null
                currentOnCameraReady()
            } catch (e: Exception) {
                Log.e("CameraViewfinder", "Camera start failed", e)
                errorMessage = "Error al iniciar la cámara: ${e.localizedMessage}"
            }
        }, mainExecutor)

        onDispose {
            disposed = true
            boundAnalysis?.clearAnalyzer()
            val currentProvider = provider
            val preview = boundPreview
            val analysis = boundAnalysis
            if (currentProvider != null && preview != null) {
                if (analysis != null) {
                    currentProvider.unbind(preview, analysis)
                } else {
                    currentProvider.unbind(preview)
                }
            }
            activeCamera = null
        }
    }

    LaunchedEffect(isTorchEnabled, activeCamera) {
        val camera = activeCamera ?: return@LaunchedEffect
        try {
            if (camera.cameraInfo.hasFlashUnit()) {
                camera.cameraControl.enableTorch(isTorchEnabled)
            }
        } catch (e: Exception) {
            Log.w("CameraViewfinder", "Torch toggle error: ${e.message}")
        }
    }

    Box(
        modifier = modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        errorMessage?.let { message ->
            Surface(
                color = Color.Black.copy(alpha = 0.85f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Text(
                    text = message,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }
}
