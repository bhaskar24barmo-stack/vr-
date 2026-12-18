package com.barmo.vr.browser

data class BrowserWindowState(
    val windowId: String,
    val title: String = "Browser",
    val url: String = "https://www.google.com",
    val progress: Int = 0,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false
)
