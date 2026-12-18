package com.barmo.vr.gestures

sealed class GestureEvent {
    data class CursorMove(val x: Float, val y: Float) : GestureEvent()
    data class PinchSelect(val x: Float, val y: Float) : GestureEvent()
    data class DragUpdate(val x: Float, val y: Float, val deltaX: Float, val deltaY: Float) : GestureEvent()
    data object DragEnd : GestureEvent()
    data object OpenGestureMenu : GestureEvent()
}
