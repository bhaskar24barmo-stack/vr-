package com.barmo.vr.tracking

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import com.barmo.vr.core.PerformanceProfile
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import kotlin.math.hypot

/**
 * MediaPipe Hand Landmarker wrapper with graceful fallback when hand_landmarker.task
 * is not bundled in assets/. Zero crashes if model is absent.
 */
class HandTrackerController(
    private val context: Context,
    private val onState: (HandLandmarkState) -> Unit,
    private val onStatusMessage: (String) -> Unit
) {
    private var handLandmarker: HandLandmarker? = null
    private var lastAnalyzedMs = 0L
    var isAvailable: Boolean = false
        private set

    fun initialize() {
        if (!assetExists(MODEL_ASSET_PATH)) {
            isAvailable = false
            onStatusMessage("Touch Mode (add hand_landmarker.task to assets/)")
            Log.w(TAG, "MediaPipe model $MODEL_ASSET_PATH missing; using touch fallback.")
            return
        }

        try {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath(MODEL_ASSET_PATH)
                .build()

            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.55f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setResultListener { result, _ -> handleResult(result) }
                .setErrorListener { err ->
                    Log.e(TAG, "MediaPipe error", err)
                    onStatusMessage("Touch Mode (Tracking Error)")
                }
                .build()

            handLandmarker = HandLandmarker.createFromOptions(context, options)
            isAvailable = true
            onStatusMessage("Hand Tracking Active")
        } catch (t: Throwable) {
            isAvailable = false
            onStatusMessage("Touch Mode (Init Failed)")
            Log.e(TAG, "Failed to initialize HandLandmarker", t)
        }
    }

    fun processFrame(imageProxy: ImageProxy, profile: PerformanceProfile) {
        val landmarker = handLandmarker ?: return
        val now = SystemClock.uptimeMillis()
        if (now - lastAnalyzedMs < profile.handTrackingIntervalMs) return
        lastAnalyzedMs = now

        try {
            val bitmap = Bitmap.createBitmap(
                imageProxy.width,
                imageProxy.height,
                Bitmap.Config.ARGB_8888
            )
            imageProxy.planes[0].buffer.rewind()
            bitmap.copyPixelsFromBuffer(imageProxy.planes[0].buffer)
            val mpImage = BitmapImageBuilder(bitmap).build()
            landmarker.detectAsync(mpImage, now)
        } catch (t: Throwable) {
            Log.e(TAG, "Frame processing failed", t)
        }
    }

    private fun handleResult(result: HandLandmarkerResult) {
        val hand = result.landmarks().firstOrNull()
        if (hand == null || hand.size < 21) {
            onState(HandLandmarkState(detected = false, timestampMs = SystemClock.uptimeMillis()))
            return
        }

        val thumbTip = hand[4]
        val indexTip = hand[8]
        val middleTip = hand[12]
        val ringTip = hand[16]
        val pinkyTip = hand[20]
        val wrist = hand[0]

        val pinchDist = hypot(thumbTip.x() - indexTip.x(), thumbTip.y() - indexTip.y())
        val isPinching = pinchDist < PINCH_THRESHOLD
        val pinchStrength = (1f - (pinchDist / 0.14f)).coerceIn(0f, 1f)

        val avgFingerSpread = listOf(indexTip, middleTip, ringTip, pinkyTip)
            .map { hypot(it.x() - wrist.x(), it.y() - wrist.y()) }
            .average()
            .toFloat()
        val isOpenPalm = !isPinching && avgFingerSpread > 0.34f

        // Mirror X so moving your hand right moves the cursor right in rear-camera passthrough
        onState(
            HandLandmarkState(
                detected = true,
                cursorX = (1f - indexTip.x()).coerceIn(0f, 1f),
                cursorY = indexTip.y().coerceIn(0f, 1f),
                isPinching = isPinching,
                pinchStrength = pinchStrength,
                isOpenPalm = isOpenPalm,
                timestampMs = SystemClock.uptimeMillis()
            )
        )
    }

    private fun assetExists(path: String): Boolean {
        return try {
            context.assets.open(path).use { true }
        } catch (_: Exception) {
            false
        }
    }

    fun close() {
        handLandmarker?.close()
        handLandmarker = null
        isAvailable = false
    }

    companion object {
        private const val TAG = "BarmoHandTracker"
        private const val MODEL_ASSET_PATH = "hand_landmarker.task"
        private const val PINCH_THRESHOLD = 0.055f
    }
}
