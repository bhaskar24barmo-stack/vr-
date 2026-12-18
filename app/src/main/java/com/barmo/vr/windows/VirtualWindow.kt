package com.barmo.vr.windows

import java.util.UUID

enum class WindowType {
    HOME,
    LAUNCHER,
    BROWSER,
    SETTINGS,
    WORKSPACE
}

data class VirtualWindow(
    val id: String = UUID.randomUUID().toString(),
    val type: WindowType,
    val title: String,
    var x: Float = 80f,
    var y: Float = 110f,
    var widthPx: Int = 620,
    var heightPx: Int = 420,
    var payloadUrl: String? = null,
    var zIndex: Int = 0,
    var isMinimized: Boolean = false
)
