package com.barmo.vr.rendering

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Hardware-adaptive head orientation tracker.
 * Uses TYPE_ROTATION_VECTOR when present, falls back to ACCELEROMETER + MAGNETIC_FIELD,
 * and gracefully stays neutral if no motion sensors are available.
 */
class HeadTracker(context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationVector = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val rotationMatrix = FloatArray(16)
    private val orientationAngles = FloatArray(3)
    private val accelValues = FloatArray(3)
    private val magValues = FloatArray(3)

    @Volatile
    var yawRad: Float = 0f
        private set

    @Volatile
    var pitchRad: Float = 0f
        private set

    private var baseYawRad: Float = 0f
    private var basePitchRad: Float = 0f

    val modeName: String
        get() = when {
            rotationVector != null -> "Rotation Vector"
            accelerometer != null && magnetometer != null -> "Accel + Magnetometer"
            accelerometer != null -> "Accelerometer Only"
            else -> "No Motion Sensors"
        }

    fun start() {
        when {
            rotationVector != null ->
                sensorManager.registerListener(this, rotationVector, SensorManager.SENSOR_DELAY_GAME)
            accelerometer != null && magnetometer != null -> {
                sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME)
                sensorManager.registerListener(this, magnetometer, SensorManager.SENSOR_DELAY_GAME)
            }
            accelerometer != null ->
                sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    fun recenter() {
        baseYawRad = yawRad + baseYawRad
        basePitchRad = pitchRad + basePitchRad
        yawRad = 0f
        pitchRad = 0f
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientationAngles)
                yawRad = orientationAngles[0] - baseYawRad
                pitchRad = orientationAngles[1] - basePitchRad
            }
            Sensor.TYPE_ACCELEROMETER -> {
                System.arraycopy(event.values, 0, accelValues, 0, 3)
                updateFallbackOrientation()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(event.values, 0, magValues, 0, 3)
                updateFallbackOrientation()
            }
        }
    }

    private fun updateFallbackOrientation() {
        if (SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magValues)) {
            SensorManager.getOrientation(rotationMatrix, orientationAngles)
            yawRad = orientationAngles[0] - baseYawRad
            pitchRad = orientationAngles[1] - basePitchRad
        } else if (magnetometer == null && accelerometer != null) {
            // Gravity provides pitch/tilt only; yaw is intentionally unavailable without a compass.
            val tiltPitch = atan2(
                -accelValues[0],
                sqrt(accelValues[1] * accelValues[1] + accelValues[2] * accelValues[2])
            )
            yawRad = 0f
            pitchRad = tiltPitch - basePitchRad
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
