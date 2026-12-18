package com.barmo.vr.core

import android.app.ActivityManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.os.PowerManager

data class DeviceCapabilities(
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdkInt: Int,
    val totalRamMb: Long,
    val hasGyroscope: Boolean,
    val hasRotationVector: Boolean,
    val hasAccelerometer: Boolean,
    val hasMagnetometer: Boolean,
    val thermalStatusLabel: String,
    val supportsMediaProjectionFgService: Boolean
) {
    val sensorSummary: String
        get() = when {
            hasRotationVector -> "Rotation Vector"
            hasGyroscope -> "Gyroscope"
            hasAccelerometer && hasMagnetometer -> "Accel + Mag Fallback"
            hasAccelerometer -> "Accel Only Fallback"
            else -> "Touch Only (No Motion Sensors)"
        }

    fun compactTelemetry(): String =
        "$model · Android $androidVersion (API $sdkInt) · ${totalRamMb}MB · $sensorSummary · $thermalStatusLabel"

    companion object {
        fun detect(context: Context): DeviceCapabilities {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)

            val thermalLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                when (pm.currentThermalStatus) {
                    PowerManager.THERMAL_STATUS_NONE -> "Cool"
                    PowerManager.THERMAL_STATUS_LIGHT -> "Light Warm"
                    PowerManager.THERMAL_STATUS_MODERATE -> "Moderate Warm"
                    PowerManager.THERMAL_STATUS_SEVERE -> "Hot (Throttle)"
                    PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
                    else -> "Normal"
                }
            } else {
                "N/A"
            }

            return DeviceCapabilities(
                manufacturer = Build.MANUFACTURER,
                model = Build.MODEL,
                androidVersion = Build.VERSION.RELEASE ?: "Unknown",
                sdkInt = Build.VERSION.SDK_INT,
                totalRamMb = memInfo.totalMem / (1024L * 1024L),
                hasGyroscope = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null,
                hasRotationVector = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null,
                hasAccelerometer = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null,
                hasMagnetometer = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null,
                thermalStatusLabel = thermalLabel,
                supportsMediaProjectionFgService = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            )
        }
    }
}
