package com.barmo.vr.rendering

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.opengl.GLSurfaceView
import android.util.AttributeSet

class VrGlSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    private val headTracker = HeadTracker(context)
    val renderer = VrStereoRenderer(headTracker)
    private var renderScale = 1f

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

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyRenderScale(w, h)
    }

    fun recenter() {
        headTracker.recenter()
    }

    fun sensorModeName(): String = headTracker.modeName

    fun submitBrowserBitmap(bitmap: Bitmap) {
        renderer.submitBrowserBitmap(bitmap)
        requestRender()
    }

    fun updateCalibration(calibration: VrCalibration) {
        renderer.calibration = calibration
    }

    fun updateRenderScale(scale: Float) {
        renderScale = scale.coerceIn(0.5f, 1f)
        applyRenderScale(width, height)
    }

    private fun applyRenderScale(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        if (renderScale >= 0.999f) {
            holder.setSizeFromLayout()
        } else {
            holder.setFixedSize(
                (width * renderScale).toInt().coerceAtLeast(1),
                (height * renderScale).toInt().coerceAtLeast(1)
            )
        }
    }
}
