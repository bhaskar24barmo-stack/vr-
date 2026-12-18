package com.barmo.vr.rendering

data class VrCalibration(
    val ipdOffset: Float = 0.035f,         // Interpupillary horizontal shift
    val panelDistance: Float = 2.4f,       // Virtual screen distance (meters scale)
    val panelScale: Float = 1.0f,          // Floating panel size multiplier
    val barrelDistortion: Float = 0.14f,   //VR Shinecon lens hint
    val yawOffsetDeg: Float = 0f,
    val pitchOffsetDeg: Float = 0f
)
