package com.barmo.vr.rendering

import android.content.Context
import android.graphics.PixelFormat
import android.opengl.GLSurfaceView
import android.util.AttributeSet

class VrGlSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    private val headTracker = HeadTracker(context)
    val renderer = VrStereoRenderer(headTracker)

    init {
        setEGLContextClientVersion(2)
        setZOrderOnTop(false)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onResume() {
        super.onResume()
        headTracker.start()
    }

    override fun onPause() {
        headTracker.stop()
        super.onPause()
    }

    fun recenter() {
        headTracker.recenter()
    }

    fun sensorModeName(): String = headTracker.modeName

    fun updateCalibration(calibration: VrCalibration) {
        renderer.calibration = calibration
    }
}
