package com.barmo.vr.rendering

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.graphics.Bitmap
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * OpenGL ES 2.0 stereoscopic side-by-side renderer for VR Shinecon headsets.
 * Renders left-eye and right-eye floating workspace panels with adjustable IPD,
 * distance, panel scale, and sensor-driven head tracking.
 */
class VrStereoRenderer(
    private val headTracker: HeadTracker
) : GLSurfaceView.Renderer {

    @Volatile
    var calibration: VrCalibration = VrCalibration()

    private var program = 0
    private var mvpHandle = 0
    private var posHandle = 0
    private var colorHandle = 0
    private var texCoordHandle = 0
    private var samplerHandle = 0
    private var texturedHandle = 0
    private var browserTextureId = 0
    private val bitmapLock = Any()
    private var pendingBrowserBitmap: Bitmap? = null
    private var hasBrowserTexture = false

    private lateinit var quadVertices: FloatBuffer
    private lateinit var mainPanelColors: FloatBuffer
    private lateinit var sidePanelColors: FloatBuffer
    private lateinit var floorGridColors: FloatBuffer
    private lateinit var textureCoordinates: FloatBuffer

    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val tempMatrix = FloatArray(16)

    private var surfaceWidth = 1
    private var surfaceHeight = 1

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.03f, 0.045f, 0.075f, 0.85f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        program = ShaderPrograms.compileProgram(
            ShaderPrograms.VERTEX_SHADER,
            ShaderPrograms.FRAGMENT_SHADER
        )
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVPMatrix")
        posHandle = GLES20.glGetAttribLocation(program, "vPosition")
        colorHandle = GLES20.glGetAttribLocation(program, "vColor")
        texCoordHandle = GLES20.glGetAttribLocation(program, "vTexCoord")
        samplerHandle = GLES20.glGetUniformLocation(program, "uTexture")
        texturedHandle = GLES20.glGetUniformLocation(program, "uTextured")
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        browserTextureId = textures[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, browserTextureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val coords = floatArrayOf(
            -1.0f,  0.62f, 0f,
            -1.0f, -0.62f, 0f,
             1.0f, -0.62f, 0f,
            -1.0f,  0.62f, 0f,
             1.0f, -0.62f, 0f,
             1.0f,  0.62f, 0f
        )
        quadVertices = toFloatBuffer(coords)
        textureCoordinates = toFloatBuffer(floatArrayOf(
            0f, 1f, 0f, 0f, 1f, 0f,
            0f, 1f, 1f, 0f, 1f, 1f
        ))
        mainPanelColors = solidQuadColor(0.22f, 0.74f, 0.97f, 0.28f)
        sidePanelColors = solidQuadColor(0.65f, 0.55f, 0.98f, 0.24f)
        floorGridColors = solidQuadColor(0.10f, 0.16f, 0.26f, 0.55f)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
    }

    override fun onDrawFrame(gl: GL10?) {
        uploadBrowserBitmap()
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val halfW = surfaceWidth / 2
        val aspect = halfW.toFloat() / surfaceHeight.toFloat()
        Matrix.frustumM(projectionMatrix, 0, -aspect * 0.6f, aspect * 0.6f, -0.6f, 0.6f, 0.8f, 20f)

        val cal = calibration
        // Left Eye Viewport
        GLES20.glViewport(0, 0, halfW, surfaceHeight)
        renderEye(eyeOffsetX = -cal.ipdOffset, cal = cal)

        // Right Eye Viewport
        GLES20.glViewport(halfW, 0, halfW, surfaceHeight)
        renderEye(eyeOffsetX = cal.ipdOffset, cal = cal)
    }

    private fun renderEye(eyeOffsetX: Float, cal: VrCalibration) {
        val yawDeg = Math.toDegrees(headTracker.yawRad.toDouble()).toFloat() + cal.yawOffsetDeg
        val pitchDeg = Math.toDegrees(headTracker.pitchRad.toDouble()).toFloat() + cal.pitchOffsetDeg

        Matrix.setLookAtM(viewMatrix, 0, eyeOffsetX, 0f, 0f, 0f, 0f, -1f, 0f, 1f, 0f)
        Matrix.rotateM(viewMatrix, 0, -pitchDeg * 0.4f, 1f, 0f, 0f)
        Matrix.rotateM(viewMatrix, 0, yawDeg * 0.4f, 0f, 1f, 0f)

        GLES20.glUseProgram(program)

        val d = cal.panelDistance
        val s = cal.panelScale

        // Center Workspace Panel
        drawPanel(0f, 0.05f, -d, 0f, 1.05f * s, 1.05f * s, mainPanelColors)
        if (hasBrowserTexture) {
            drawBrowserPanel(0f, 0.05f, -d + 0.008f, 1.05f * s, 1.05f * s)
        }
        // Left App Launcher Panel
        drawPanel(-2.05f * s, 0.02f, -d + 0.35f, 24f, 0.72f * s, 0.78f * s, sidePanelColors)
        // Right Browser Panel
        drawPanel(2.05f * s, 0.02f, -d + 0.35f, -24f, 0.72f * s, 0.78f * s, sidePanelColors)
        // Subtle Reference Floor Plane
        drawPanel(0f, -1.35f, -d, -90f, 3.2f, 2.2f, floorGridColors, rotateX = true)
    }

    fun submitBrowserBitmap(bitmap: Bitmap) {
        synchronized(bitmapLock) {
            pendingBrowserBitmap?.recycle()
            pendingBrowserBitmap = bitmap
        }
    }

    private fun uploadBrowserBitmap() {
        val bitmap = synchronized(bitmapLock) {
            pendingBrowserBitmap.also { pendingBrowserBitmap = null }
        } ?: return
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, browserTextureId)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        bitmap.recycle()
        hasBrowserTexture = true
    }

    private fun drawBrowserPanel(x: Float, y: Float, z: Float, scaleX: Float, scaleY: Float) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.scaleM(modelMatrix, 0, scaleX, scaleY, 1f)
        Matrix.multiplyMM(tempMatrix, 0, viewMatrix, 0, modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, tempMatrix, 0)
        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glUniform1i(texturedHandle, 1)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, browserTextureId)
        GLES20.glUniform1i(samplerHandle, 0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, quadVertices)
        GLES20.glEnableVertexAttribArray(texCoordHandle)
        GLES20.glVertexAttribPointer(texCoordHandle, 2, GLES20.GL_FLOAT, false, 0, textureCoordinates)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(texCoordHandle)
        GLES20.glUniform1i(texturedHandle, 0)
    }

    private fun drawPanel(
        x: Float,
        y: Float,
        z: Float,
        angleDeg: Float,
        scaleX: Float,
        scaleY: Float,
        colorBuffer: FloatBuffer,
        rotateX: Boolean = false
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        if (rotateX) {
            Matrix.rotateM(modelMatrix, 0, angleDeg, 1f, 0f, 0f)
        } else {
            Matrix.rotateM(modelMatrix, 0, angleDeg, 0f, 1f, 0f)
        }
        Matrix.scaleM(modelMatrix, 0, scaleX, scaleY, 1f)

        Matrix.multiplyMM(tempMatrix, 0, viewMatrix, 0, modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, tempMatrix, 0)

        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glUniform1i(texturedHandle, 0)

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, quadVertices)

        GLES20.glEnableVertexAttribArray(colorHandle)
        GLES20.glVertexAttribPointer(colorHandle, 4, GLES20.GL_FLOAT, false, 0, colorBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)

        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(colorHandle)
    }

    private fun solidQuadColor(r: Float, g: Float, b: Float, a: Float): FloatBuffer {
        val arr = FloatArray(6 * 4)
        for (i in 0 until 6) {
            arr[i * 4] = r
            arr[i * 4 + 1] = g
            arr[i * 4 + 2] = b
            arr[i * 4 + 3] = a
        }
        return toFloatBuffer(arr)
    }

    private fun toFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }
}
