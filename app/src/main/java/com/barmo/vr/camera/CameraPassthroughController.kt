package com.barmo.vr.camera

import android.content.Context
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.barmo.vr.core.PerformanceProfile
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Manages live rear-camera passthrough and low-latency ImageAnalysis frames for MediaPipe.
 */
class CameraPassthroughController(
    private val context: Context,
    private val onFrame: (ImageProxy) -> Unit,
    private val onCameraError: (String) -> Unit
) {
    private var cameraProvider: ProcessCameraProvider? = null
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var isStarted = false
    private var startPending = false
    private var requestId = 0

    fun start(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        profile: PerformanceProfile
    ) {
        if (isStarted || startPending) return
        startPending = true
        val thisRequest = ++requestId
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (thisRequest != requestId) return@addListener
            startPending = false
            try {
                val provider = future.get()
                cameraProvider = provider
                bindUseCases(provider, lifecycleOwner, previewView, profile)
                isStarted = true
            } catch (t: Throwable) {
                Log.e(TAG, "Camera initialization failed", t)
                onCameraError(t.message ?: "Camera unavailable")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun bindUseCases(
        provider: ProcessCameraProvider,
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        profile: PerformanceProfile
    ) {
        provider.unbindAll()

        val preview = Preview.Builder()
            .build()
            .also { it.setSurfaceProvider(previewView.surfaceProvider) }

        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    profile.analysisResolution,
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                )
            )
            .build()

        val imageAnalysis = ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
            .also { analysis ->
                analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    try {
                        if (profile.enablePassthroughAnalysis) {
                            onFrame(imageProxy)
                        }
                    } finally {
                        imageProxy.close()
                    }
                }
            }

        val selector = CameraSelector.Builder()
            .requireLensFacing(CameraSelector.LENS_FACING_BACK)
            .build()

        provider.bindToLifecycle(lifecycleOwner, selector, preview, imageAnalysis)
    }

    fun stop() {
        requestId++
        startPending = false
        cameraProvider?.unbindAll()
        isStarted = false
    }

    fun release() {
        stop()
        analysisExecutor.shutdown()
    }

    val running: Boolean
        get() = isStarted

    companion object {
        private const val TAG = "BarmoCamera"
    }
}
