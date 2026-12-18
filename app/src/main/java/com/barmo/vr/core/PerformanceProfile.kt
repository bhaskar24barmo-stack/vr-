package com.barmo.vr.core

import android.util.Size

/**
 * Tuned for Vivo Y28 5G (MediaTek Dimensity 6020, 8GB RAM).
 * LOW mode reduces camera analysis resolution, MediaPipe cadence, and GL draw load
 * to limit battery drain and thermal buildup inside enclosed VR Shinecon headsets.
 */
enum class PerformanceMode {
    STANDARD,
    LOW
}

data class PerformanceProfile(
    val mode: PerformanceMode,
    val analysisResolution: Size,
    val handTrackingIntervalMs: Long,
    val maxVirtualWindows: Int,
    val glRenderScale: Float,
    val enablePassthroughAnalysis: Boolean
) {
    companion object {
        fun forMode(mode: PerformanceMode): PerformanceProfile = when (mode) {
            PerformanceMode.STANDARD -> PerformanceProfile(
                mode = PerformanceMode.STANDARD,
                analysisResolution = Size(640, 480),
                handTrackingIntervalMs = 50L, // ~20 Hz hand tracking
                maxVirtualWindows = 5,
                glRenderScale = 1.0f,
                enablePassthroughAnalysis = true
            )
            PerformanceMode.LOW -> PerformanceProfile(
                mode = PerformanceMode.LOW,
                analysisResolution = Size(480, 360),
                handTrackingIntervalMs = 100L, // ~10 Hz hand tracking
                maxVirtualWindows = 3,
                glRenderScale = 0.75f,
                enablePassthroughAnalysis = true
            )
        }
    }
}
