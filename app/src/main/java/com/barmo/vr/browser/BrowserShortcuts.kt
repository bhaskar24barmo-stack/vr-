package com.barmo.vr.browser

data class BrowserShortcut(val title: String, val url: String)

object BrowserShortcuts {
    val DEFAULT = listOf(
        BrowserShortcut("Google", "https://www.google.com"),
        BrowserShortcut("YouTube", "https://m.youtube.com"),
        BrowserShortcut("WhatsApp Web", "https://web.whatsapp.com"),
        BrowserShortcut("Instagram", "https://www.instagram.com")
    )

    fun normalizeInputToUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "https://www.google.com"
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${android.net.Uri.encode(trimmed)}"
        }
    }
}
