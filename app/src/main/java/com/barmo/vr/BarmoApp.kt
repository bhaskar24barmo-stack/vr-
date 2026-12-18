package com.barmo.vr

import android.app.Application
import com.barmo.vr.core.db.BarmoDatabase
import com.barmo.vr.settings.SettingsRepository

class BarmoApp : Application() {
    lateinit var database: BarmoDatabase
        private set
    lateinit var settingsRepository: SettingsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = BarmoDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
    }
}
