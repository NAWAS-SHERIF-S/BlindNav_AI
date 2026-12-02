package com.blindnavai.app.camera

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import android.view.Surface
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.blindnavai.app.utilities.ImageUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Shared, lifecycle-aware CameraX manager used by both Navigation Assistant (Preview +
 * ImageAnalysis with STRATEGY_KEEP_ONLY_LATEST) and Reading Assistant (Preview +
 * ImageCapture in MAXIMIZE_QUALITY mode).
 */
class SharedCameraManager(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val coordinator = CameraSessionCoordinator()

    @Volatile
    private var lastProcessedFrameUptimeMs: Long = 0L

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null
    private var activeImageCapture: ImageCapture? = null

    private val _sessionStatus = MutableStateFlow<CameraSessionStatus>(CameraSessionStatus.Idle)
    val sessionStatus: StateFlow<CameraSessionStatus> = _sessionStatus.asStateFlow()

    fun bindSession(
        ownerId: String,
        mode: CameraMode,
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        minAnalysisIntervalMs: Long = 85L,
        canProcessAnalysisFrame: (() -> Boolean)? = null,
        onAnalysisFrame: ((Bitmap) -> Unit)? = null
    ) {
        if (!appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            _sessionStatus.value = CameraSessionStatus.Unavailable(
                "No camera hardware is available on this device."
            )
            return
        }

        val token = coordinator.acquire(ownerId, mode)
        _sessionStatus.value = CameraSessionStatus.Initializing(mode)

        val providerFuture = ProcessCameraProvider.getInstance(appContext)
        providerFuture.addListener(
            {
                if (!coordinator.shouldAccept(ownerId, token)) {
                    return@addListener
                }

                runCatching {
                    val provider = providerFuture.get()
                    cameraProvider = provider

                    if (!provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                        coordinator.releaseIfOwner(ownerId)
                        _sessionStatus.value = CameraSessionStatus.Unavailable(
                            "No rear camera is available on this device."
                        )
                        return@addListener
                    }

                    val targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0

                    val analysisResolutionSelector = ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(640, 480),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                            )
                        )
                        .build()

                    val previewResolutionSelector = ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                        .build()

                    val preview = Preview.Builder()
                        .setResolutionSelector(previewResolutionSelector)
                        .setTargetRotation(targetRotation)
                        .build()
                        .also { it.surfaceProvider = previewView.surfaceProvider }

                    provider.unbindAll()
                    activeImageCapture = null
                    boundCamera = null

                    val camera = when (mode) {
                        CameraMode.NAVIGATION_ANALYSIS -> {
                            val imageAnalysis = ImageAnalysis.Builder()
                                .setResolutionSelector(analysisResolutionSelector)
                                .setTargetRotation(targetRotation)
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                                .build()
                                .also { analysis ->
                                    analysis.setAnalyzer(cameraExecutor) { imageProxy: ImageProxy ->
                                        try {
                                            val nowUptime = SystemClock.uptimeMillis()
                                            val intervalReady = (nowUptime - lastProcessedFrameUptimeMs) >= minAnalysisIntervalMs
                                            val consumerReady = canProcessAnalysisFrame?.invoke() ?: true
                                            if (coordinator.shouldAccept(ownerId, token) &&
                                                onAnalysisFrame != null &&
                                                intervalReady &&
                                                consumerReady
                                            ) {
                                                lastProcessedFrameUptimeMs = nowUptime
                                                // 640px is 2x EfficientDet-Lite0's 320px input, saving memory & CPU
                                                val bitmap = ImageUtils.imageProxyToUprightBitmap(
                                                    imageProxy = imageProxy,
                                                    maxDimensionPx = 640
                                                )
                                                onAnalysisFrame(bitmap)
                                            }
                                        } catch (_: Throwable) {
                                            // Prevent analyzer crash; ImageProxy is closed in finally.
                                        } finally {
                                            imageProxy.close()
                                        }
                                    }
                                }

                            provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                imageAnalysis
                            )
                        }

                        CameraMode.READING_CAPTURE -> {
                            val captureResolutionSelector = ResolutionSelector.Builder()
                                .setAspectRatioStrategy(
                                    AspectRatioStrategy(
                                        AspectRatio.RATIO_4_3,
                                        AspectRatioStrategy.FALLBACK_RULE_AUTO
                                    )
                                )
                                .build()

                            val imageCapture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                                .setResolutionSelector(captureResolutionSelector)
                                .setTargetRotation(targetRotation)
                                .setFlashMode(ImageCapture.FLASH_MODE_OFF)
                                .build()
                            activeImageCapture = imageCapture

                            provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                imageCapture
                            )
                        }
                    }

                    boundCamera = camera
                    val hasFlash = camera.cameraInfo.hasFlashUnit()
                    _sessionStatus.value = CameraSessionStatus.Active(
                        mode = mode,
                        hasFlashUnit = hasFlash,
                        isTorchEnabled = false
                    )
                }.onFailure { error ->
                    if (coordinator.shouldAccept(ownerId, token)) {
                        coordinator.releaseIfOwner(ownerId)
                        _sessionStatus.value = CameraSessionStatus.Error(
                            error.message ?: "Failed to initialize rear camera."
                        )
                    }
                }
            },
            ContextCompat.getMainExecutor(appContext)
        )
    }

    fun captureHighQualityDocument(
        ownerId: String,
        onCaptured: (Bitmap) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        if (!coordinator.isActiveOwner(ownerId)) {
            onError(IllegalStateException("Camera session is not active for reading mode."))
            return
        }
        val imageCapture = activeImageCapture ?: run {
            onError(IllegalStateException("Document capture is not ready yet."))
            return
        }

        imageCapture.takePicture(
            cameraExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(imageProxy: ImageProxy) {
                    try {
                        val bitmap = ImageUtils.imageProxyToUprightBitmap(
                            imageProxy = imageProxy,
                            maxDimensionPx = 2048
                        )
                        onCaptured(bitmap)
                    } catch (t: Throwable) {
                        onError(t)
                    } finally {
                        imageProxy.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onError(exception)
                }
            }
        )
    }

    fun setTorchEnabled(ownerId: String, enabled: Boolean): Result<Boolean> {
        if (!coordinator.isActiveOwner(ownerId)) {
            return Result.failure(IllegalStateException("Camera is not active."))
        }
        val camera = boundCamera
            ?: return Result.failure(IllegalStateException("Camera is not bound yet."))
        if (!camera.cameraInfo.hasFlashUnit()) {
            return Result.failure(UnsupportedOperationException("Flashlight is not available on this device."))
        }
        camera.cameraControl.enableTorch(enabled)
        val current = _sessionStatus.value
        if (current is CameraSessionStatus.Active) {
            _sessionStatus.value = current.copy(isTorchEnabled = enabled)
        }
        return Result.success(enabled)
    }

    fun hasFlashUnit(): Boolean = boundCamera?.cameraInfo?.hasFlashUnit() == true

    fun release(ownerId: String) {
        if (!coordinator.releaseIfOwner(ownerId)) {
            return
        }
        unbindOnMainThread()
    }

    fun shutdown() {
        coordinator.forceReleaseAll()
        unbindOnMainThread()
        cameraExecutor.shutdown()
    }

    private fun unbindOnMainThread() {
        val cleanup = {
            runCatching {
                boundCamera?.cameraControl?.enableTorch(false)
            }
            runCatching {
                cameraProvider?.unbindAll()
            }
            boundCamera = null
            activeImageCapture = null
            _sessionStatus.value = CameraSessionStatus.Idle
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            cleanup()
        } else {
            mainHandler.post(cleanup)
        }
    }
}
