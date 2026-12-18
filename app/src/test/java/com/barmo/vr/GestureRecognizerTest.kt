package com.barmo.vr

import com.barmo.vr.gestures.GestureEvent
import com.barmo.vr.gestures.GestureRecognizer
import com.barmo.vr.tracking.HandLandmarkState
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureRecognizerTest {

    @Test
    fun pinchStartsDragAndReleaseEndsIt() {
        val recognizer = GestureRecognizer()

        val downEvents = recognizer.consume(
            HandLandmarkState(
                detected = true,
                cursorX = 0.2f,
                cursorY = 0.3f,
                isPinching = true,
                timestampMs = 100L
            )
        )
        assertTrue(downEvents.any { it is GestureEvent.PinchSelect })

        val moveEvents = recognizer.consume(
            HandLandmarkState(
                detected = true,
                cursorX = 0.4f,
                cursorY = 0.5f,
                isPinching = true,
                timestampMs = 150L
            )
        )
        assertTrue(moveEvents.any { it is GestureEvent.DragUpdate })

        val upEvents = recognizer.consume(
            HandLandmarkState(
                detected = true,
                cursorX = 0.4f,
                cursorY = 0.5f,
                isPinching = false,
                timestampMs = 200L
            )
        )
        assertTrue(upEvents.any { it is GestureEvent.DragEnd })
    }
}
