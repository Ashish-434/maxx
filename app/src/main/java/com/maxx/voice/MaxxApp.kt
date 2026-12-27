/* Application entry point */
package com.maxx.voice

import android.app.Application
import com.maxx.voice.core.*
import com.maxx.voice.ui.*

class MaxxApp : Application() {

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var screenCaptureManager: ScreenCaptureManager
        private set

    lateinit var orchestrator: MaxxOrchestrator
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        screenCaptureManager = ScreenCaptureManager(this)
        orchestrator = MaxxOrchestrator(this, settingsRepository, screenCaptureManager)
    }
}
