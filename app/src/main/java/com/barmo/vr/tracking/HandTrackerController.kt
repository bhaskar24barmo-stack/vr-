package com.barmo.vr.tracking

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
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
                    isAvailable = false
                    handLandmarker?.close()
                    handLandmarker = null
                    onState(HandLandmarkState(detected = false, timestampMs = SystemClock.uptimeMillis()))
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
            val plane = imageProxy.planes.firstOrNull() ?: return
            val source = plane.buffer.duplicate()
            val start = source.position()
            val pixels = IntArray(imageProxy.width * imageProxy.height)
            for (y in 0 until imageProxy.height) {
                val rowStart = start + y * plane.rowStride
                for (x in 0 until imageProxy.width) {
                    val pixelStart = rowStart + x * plane.pixelStride
                    val red = source.get(pixelStart).toInt() and 0xff
                    val green = source.get(pixelStart + 1).toInt() and 0xff
                    val blue = source.get(pixelStart + 2).toInt() and 0xff
                    val alpha = source.get(pixelStart + 3).toInt() and 0xff
                    pixels[y * imageProxy.width + x] =
                        (alpha shl 24) or (red shl 16) or (green shl 8) or blue
                }
            }
            val bitmap = Bitmap.createBitmap(
                pixels,
                imageProxy.width,
                imageProxy.height,
                Bitmap.Config.ARGB_8888
            )
            val rotation = imageProxy.imageInfo.rotationDegrees
            val oriented = if (rotation == 0) bitmap else {
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply {
                    postRotate(rotation.toFloat())
                }, true).also { if (it !== bitmap) bitmap.recycle() }
            }
            val mpImage = BitmapImageBuilder(oriented).build()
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
