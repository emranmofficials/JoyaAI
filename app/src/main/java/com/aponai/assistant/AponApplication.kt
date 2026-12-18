package com.aponai.assistant

import android.app.Application
import com.aponai.assistant.core.firebase.FirebaseConfigStatus
import com.aponai.assistant.core.firebase.FirebaseInitializer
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
 * Initializes guarded Firebase Auth/Firestore/AppCheck foundation alongside
 * existing single-controller Gemini Live, Audio, Wake/Sleep, and Tool systems.
 */
class AponApplication : Application() {

    lateinit var controller: JoyaController
        private set

    @Volatile
    var firebaseConfigStatus: FirebaseConfigStatus = FirebaseConfigStatus(
        hasGoogleAppId = false,
        hasWebClientId = false,
        firebaseAppInitialized = false,
        appCheckConfigured = false,
        missingItems = emptyList()
    )
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        AppLogger.i("App", "${AponAppConfig.BRAND_NAME_EN} initialized (${AponAppConfig.PACKAGE_ID})")
        firebaseConfigStatus = FirebaseInitializer.initializeSafely(this, BuildConfig.DEBUG)
        controller = JoyaController.get(this)
    }

    companion object {
        @Volatile
        var instance: AponApplication? = null
            private set
    }
}
