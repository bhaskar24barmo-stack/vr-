package com.barmo.vr.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import androidx.core.content.ContextCompat

/**
 * Wraps Android's official MediaProjection consent flow without bypassing OS security.
 */
class ScreenCaptureManager(private val context: Context) {

    private val projectionManager =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

    var activeProjection: MediaProjection? = null
        private set

    fun createConsentIntent(): Intent = projectionManager.createScreenCaptureIntent()

    fun onConsentResult(resultCode: Int, data: Intent?): Boolean {
        if (resultCode != Activity.RESULT_OK || data == null) {
            return false
        }
        val fgIntent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_START
        }
        ContextCompat.startForegroundService(context, fgIntent)

        activeProjection?.stop()
        activeProjection = projectionManager.getMediaProjection(resultCode, data)
        return activeProjection != null
    }

    fun stopCapture() {
        activeProjection?.stop()
        activeProjection = null
        val stopIntent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_STOP
        }
        context.startService(stopIntent)
    }

    val isCapturing: Boolean
        get() = activeProjection != null
}
