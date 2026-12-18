package com.aponai.assistant

import android.app.Application
import com.aponai.assistant.data.AppLogger
import com.aponai.assistant.service.JoyaController

/**
 * Centralized Apon AI application configuration constants.
 */
object AponAppConfig {
    const val BRAND_NAME_EN = "Apon AI"
    const val BRAND_NAME_BN = "আপন AI"
    const val TAGLINE_EN = "Your AI. Your Identity."
    const val PACKAGE_ID = BuildConfig.APPLICATION_ID
}

/**
 * Process-wide Application entry point for Apon AI.
 * Keeps existing lazy single-controller initialization intact while preparing
 * centralized configuration, diagnostics logging, and future Firebase setup.
 */
class AponApplication : Application() {

    lateinit var controller: JoyaController
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        AppLogger.i("App", "${AponAppConfig.BRAND_NAME_EN} initialized (${AponAppConfig.PACKAGE_ID})")
        controller = JoyaController.get(this)
    }

    companion object {
        @Volatile
        var instance: AponApplication? = null
            private set
    }
}
