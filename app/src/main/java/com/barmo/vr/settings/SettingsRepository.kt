package com.barmo.vr.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.barmo.vr.core.PerformanceMode
import com.barmo.vr.rendering.VrCalibration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "barmo_vr_settings")

data class BarmoSettings(
    val performanceMode: PerformanceMode = PerformanceMode.STANDARD,
    val passthroughEnabled: Boolean = true,
    val handTrackingEnabled: Boolean = true,
    val calibration: VrCalibration = VrCalibration()
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val PERF_MODE = stringPreferencesKey("performance_mode")
        val PASSTHROUGH = booleanPreferencesKey("passthrough_enabled")
        val HAND_TRACKING = booleanPreferencesKey("hand_tracking_enabled")
        val IPD = floatPreferencesKey("vr_ipd")
        val PANEL_DISTANCE = floatPreferencesKey("vr_panel_distance")
        val PANEL_SCALE = floatPreferencesKey("vr_panel_scale")
    }

    val settingsFlow: Flow<BarmoSettings> = context.dataStore.data.map { prefs ->
        val mode = try {
            PerformanceMode.valueOf(prefs[Keys.PERF_MODE] ?: PerformanceMode.STANDARD.name)
        } catch (_: Exception) {
            PerformanceMode.STANDARD
        }
        BarmoSettings(
            performanceMode = mode,
            passthroughEnabled = prefs[Keys.PASSTHROUGH] ?: true,
            handTrackingEnabled = prefs[Keys.HAND_TRACKING] ?: true,
            calibration = VrCalibration(
                ipdOffset = prefs[Keys.IPD] ?: 0.035f,
                panelDistance = prefs[Keys.PANEL_DISTANCE] ?: 2.4f,
                panelScale = prefs[Keys.PANEL_SCALE] ?: 1.0f
            )
        )
    }

    suspend fun setPerformanceMode(mode: PerformanceMode) {
        context.dataStore.edit { it[Keys.PERF_MODE] = mode.name }
    }

    suspend fun setPassthroughEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PASSTHROUGH] = enabled }
    }

    suspend fun setHandTrackingEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAND_TRACKING] = enabled }
    }

    suspend fun updateCalibration(cal: VrCalibration) {
        context.dataStore.edit {
            it[Keys.IPD] = cal.ipdOffset
            it[Keys.PANEL_DISTANCE] = cal.panelDistance
            it[Keys.PANEL_SCALE] = cal.panelScale
        }
    }
}
