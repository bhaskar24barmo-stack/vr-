package com.barmo.vr.windows

import com.barmo.vr.core.PerformanceProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages virtual desktop window state: creation, z-ordering, dragging, resizing, and limits.
 */
class WindowManager {
    private val _windows = MutableStateFlow<List<VirtualWindow>>(emptyList())
    val windows: StateFlow<List<VirtualWindow>> = _windows.asStateFlow()

    private var zCounter = 1

    fun openWindow(
        type: WindowType,
        title: String,
        profile: PerformanceProfile,
        payloadUrl: String? = null
    ): VirtualWindow? {
        val current = _windows.value.toMutableList()
        if (current.size >= profile.maxVirtualWindows) {
            // Bring oldest matching type to front or reject politely if capped
            val existing = current.firstOrNull { it.type == type }
            if (existing != null) {
                focus(existing.id)
                return existing
            }
            return null
        }

        val offset = (current.size % 4) * 34f
        val window = VirtualWindow(
            type = type,
            title = title,
            x = 70f + offset,
            y = 95f + offset,
            widthPx = if (type == WindowType.BROWSER) 700 else 560,
            heightPx = if (type == WindowType.BROWSER) 450 else 390,
            payloadUrl = payloadUrl,
            zIndex = zCounter++
        )
        current.add(window)
        _windows.value = current
        return window
    }

    fun close(windowId: String) {
        _windows.value = _windows.value.filterNot { it.id == windowId }
    }

    fun minimize(windowId: String) {
        _windows.value = _windows.value.map {
            if (it.id == windowId) it.copy(isMinimized = true) else it
        }
    }

    fun focus(windowId: String) {
        _windows.value = _windows.value.map {
            if (it.id == windowId) it.copy(zIndex = zCounter++, isMinimized = false) else it
        }.sortedBy { it.zIndex }
    }

    fun move(windowId: String, newX: Float, newY: Float) {
        _windows.value = _windows.value.map {
            if (it.id == windowId) it.copy(x = newX.coerceAtLeast(0f), y = newY.coerceAtLeast(0f)) else it
        }
    }

    fun resize(windowId: String, widthPx: Int, heightPx: Int) {
        _windows.value = _windows.value.map {
            if (it.id == windowId) {
                it.copy(
                    widthPx = widthPx.coerceIn(320, 1400),
                    heightPx = heightPx.coerceIn(240, 820)
                )
            } else it
        }
    }

    fun replaceAll(restored: List<VirtualWindow>) {
        zCounter = (restored.maxOfOrNull { it.zIndex } ?: 0) + 1
        _windows.value = restored
    }

    fun clear() {
        _windows.value = emptyList()
    }
}
