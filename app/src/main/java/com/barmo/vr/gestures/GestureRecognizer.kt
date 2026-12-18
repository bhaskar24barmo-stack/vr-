package com.barmo.vr.gestures

import com.barmo.vr.tracking.HandLandmarkState

/**
 * Converts raw hand landmarks into discrete spatial gestures:
 * cursor movement, pinch select, pinch drag, and open-palm menu hold.
 */
class GestureRecognizer {
    private var wasPinching = false
    private var lastX = 0.5f
    private var lastY = 0.5f
    private var openPalmStartMs = 0L
    private var menuTriggeredForHold = false

    fun consume(state: HandLandmarkState): List<GestureEvent> {
        if (!state.detected) {
            val out = mutableListOf<GestureEvent>()
            if (wasPinching) out.add(GestureEvent.DragEnd)
            wasPinching = false
            openPalmStartMs = 0L
            menuTriggeredForHold = false
            return out
        }

        val events = mutableListOf<GestureEvent>()
        events.add(GestureEvent.CursorMove(state.cursorX, state.cursorY))

        if (state.isPinching && !wasPinching) {
            events.add(GestureEvent.PinchSelect(state.cursorX, state.cursorY))
        } else if (state.isPinching && wasPinching) {
            val dx = state.cursorX - lastX
            val dy = state.cursorY - lastY
            events.add(GestureEvent.DragUpdate(state.cursorX, state.cursorY, dx, dy))
        } else if (!state.isPinching && wasPinching) {
            events.add(GestureEvent.DragEnd)
        }

        if (state.isOpenPalm) {
            if (openPalmStartMs == 0L) {
                openPalmStartMs = state.timestampMs
            } else if (!menuTriggeredForHold && state.timestampMs - openPalmStartMs > 900L) {
                events.add(GestureEvent.OpenGestureMenu)
                menuTriggeredForHold = true
            }
        } else {
            openPalmStartMs = 0L
            menuTriggeredForHold = false
        }

        wasPinching = state.isPinching
        lastX = state.cursorX
        lastY = state.cursorY
        return events
    }
}
