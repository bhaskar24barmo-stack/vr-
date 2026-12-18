package com.barmo.vr.browser

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Handles navigation safely inside BARMO VR WebView windows and provides an external-browser
 * fallback for unsupported schemes or pages that refuse WebView rendering.
 */
class BarmoWebViewClient(
    private val context: Context,
    private val onPageUpdated: (url: String, loading: Boolean) -> Unit,
    private val onIncompatibleUrl: (url: String) -> Unit
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val uri = request?.url ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme == "http" || scheme == "https") {
            return false
        }
        // Intent / mailto / tel / app deep links open externally
        openExternally(uri.toString())
        return true
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        if (url != null) onPageUpdated(url, true)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        if (url != null) onPageUpdated(url, false)
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
    ) {
        if (request?.isForMainFrame == true) {
            onIncompatibleUrl(request.url.toString())
        }
    }

    fun openExternally(url: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
