package com.barmo.vr.tracking

data class HandLandmarkState(
    val detected: Boolean = false,
    val cursorX: Float = 0.5f,      // Normalized [0..1]
    val cursorY: Float = 0.5f,      // Normalized [0..1]
    val isPinching: Boolean = false,
    val pinchStrength: Float = 0f,
    val isOpenPalm: Boolean = false,
    val timestampMs: Long = 0L
)
