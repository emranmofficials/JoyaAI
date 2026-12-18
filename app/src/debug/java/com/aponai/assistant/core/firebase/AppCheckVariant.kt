package com.aponai.assistant.core.firebase

import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Debug variant: installs the App Check debug provider.
 * The debug provider is never part of the release classpath.
 */
internal fun FirebaseAppCheck.installVariantAppCheckProvider() {
    installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
}
