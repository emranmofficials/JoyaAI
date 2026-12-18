package com.aponai.assistant.core.firebase

import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/**
 * Release variant: installs the production Play Integrity App Check provider.
 * The debug provider is not referenced here and is not on the release classpath.
 */
internal fun FirebaseAppCheck.installVariantAppCheckProvider() {
    installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
}
