package com.aponai.assistant.core.firebase

import android.content.Context
import com.aponai.assistant.data.AppLogger
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings

data class FirebaseConfigStatus(
    val hasGoogleAppId: Boolean,
    val hasWebClientId: Boolean,
    val firebaseAppInitialized: Boolean,
    val appCheckConfigured: Boolean,
    val missingItems: List<String>
) {
    val isLiveFirebaseReady: Boolean
        get() = hasGoogleAppId && hasWebClientId && firebaseAppInitialized
}

data class AuthErrorInfo(
    val code: String,
    val messageEn: String,
    val messageBn: String,
    val isCancellation: Boolean = false,
    val isNetworkError: Boolean = false,
    val isDisabledOrDeletedAccount: Boolean = false
)

/**
 * Pure JVM-testable validators and runtime-guarded initializer for Firebase Auth,
 * Cloud Firestore, and Firebase App Check.
 * Never fabricates credentials and never logs API keys, ID tokens, or UIDs in raw form.
 */
object FirebaseInitializer {

    private const val RES_GOOGLE_APP_ID = "google_app_id"
    private const val RES_WEB_CLIENT_ID = "default_web_client_id"

    fun inspectRuntimeConfig(context: Context): FirebaseConfigStatus {
        val appId = resolveStringResource(context, RES_GOOGLE_APP_ID)
        val webClientId = resolveStringResource(context, RES_WEB_CLIENT_ID)
        val hasAppId = !appId.isNullOrBlank()
        val hasWebClient = !webClientId.isNullOrBlank()
        val missing = buildList {
            if (!hasAppId) add("app/google-services.json (google_app_id missing)")
            if (!hasWebClient) add("Firebase OAuth Web Client ID (default_web_client_id missing; register SHA-1 & enable Google provider)")
        }
        val initialized = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
        return FirebaseConfigStatus(
            hasGoogleAppId = hasAppId,
            hasWebClientId = hasWebClient,
            firebaseAppInitialized = initialized,
            appCheckConfigured = false,
            missingItems = missing
        )
    }

    fun resolveWebClientId(context: Context): String? {
        return resolveStringResource(context, RES_WEB_CLIENT_ID)?.takeIf { it.isNotBlank() }
    }

    fun initializeSafely(context: Context, isDebugBuild: Boolean): FirebaseConfigStatus {
        val appContext = context.applicationContext
        val preCheck = inspectRuntimeConfig(appContext)
        if (!preCheck.hasGoogleAppId) {
            AppLogger.w("Firebase", "Firebase config missing; continuing safely in local mode")
            return preCheck
        }

        val appReady = runCatching {
            FirebaseApp.getApps(appContext).firstOrNull() ?: FirebaseApp.initializeApp(appContext)
        }.onFailure { err ->
            AppLogger.e("Firebase", "FirebaseApp init failed: ${err.javaClass.simpleName}")
        }.getOrNull() != null

        if (!appReady) {
            return preCheck.copy(firebaseAppInitialized = false)
        }

        runCatching {
            val firestore = FirebaseFirestore.getInstance()
            val settings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                .build()
            firestore.firestoreSettings = settings
        }.onFailure { err ->
            AppLogger.w("Firebase", "Firestore cache config skipped: ${err.javaClass.simpleName}")
        }

        val appCheckOk = runCatching {
            val appCheck = FirebaseAppCheck.getInstance()
            val factory = if (isDebugBuild) {
                DebugAppCheckProviderFactory.getInstance()
            } else {
                PlayIntegrityAppCheckProviderFactory.getInstance()
            }
            appCheck.installAppCheckProviderFactory(factory)
            true
        }.onFailure { err ->
            AppLogger.w("Firebase", "AppCheck setup skipped: ${err.javaClass.simpleName}")
        }.getOrDefault(false)

        val missing = buildList {
            if (!preCheck.hasWebClientId) {
                add("Firebase OAuth Web Client ID (default_web_client_id missing)")
            }
        }
        AppLogger.i("Firebase", "Firebase foundation ready (app=$appReady, appCheck=$appCheckOk)")
        return FirebaseConfigStatus(
            hasGoogleAppId = preCheck.hasGoogleAppId,
            hasWebClientId = preCheck.hasWebClientId,
            firebaseAppInitialized = true,
            appCheckConfigured = appCheckOk,
            missingItems = missing
        )
    }

    /**
     * Validates structural integrity of a Google OIDC ID token (JWT 3 base64url segments)
     * without storing or logging any token material.
     */
    fun validateGoogleIdToken(rawToken: String?): Result<String> {
        val trimmed = rawToken?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("empty_google_token"))
        }
        val parts = trimmed.split('.')
        if (parts.size != 3 || parts.any { it.isBlank() } || trimmed.length < 32) {
            return Result.failure(IllegalArgumentException("malformed_google_id_token"))
        }
        return Result.success(trimmed)
    }

    fun mapAuthFailure(error: Throwable): AuthErrorInfo {
        val msgLower = error.message.orEmpty().lowercase()
        return when {
            msgLower.contains("cancelled") || msgLower.contains("canceled") -> AuthErrorInfo(
                code = "sign_in_cancelled",
                messageEn = "Google Sign-In was cancelled.",
                messageBn = "Google সাইন-ইন বাতিল করা হয়েছে।",
                isCancellation = true
            )
            error is FirebaseNetworkException || msgLower.contains("network") -> AuthErrorInfo(
                code = "network_error",
                messageEn = "Network error during authentication. Check your connection and try again.",
                messageBn = "ইন্টারনেট সংযোগে সমস্যা হয়েছে। সংযোগ যাচাই করে আবার চেষ্টা করুন।",
                isNetworkError = true
            )
            error is FirebaseAuthInvalidUserException ||
                msgLower.contains("user_disabled") ||
                msgLower.contains("user-not-found") ||
                msgLower.contains("user_not_found") -> AuthErrorInfo(
                code = "account_unavailable",
                messageEn = "This Google account is disabled, deleted, or expired. Please sign in again.",
                messageBn = "এই অ্যাকাউন্টটি নিষ্ক্রিয়, মুছে ফেলা বা মেয়াদোত্তীর্ণ হয়েছে। অনুগ্রহ করে আবার সাইন-ইন করুন।",
                isDisabledOrDeletedAccount = true
            )
            error is FirebaseAuthInvalidCredentialsException ||
                msgLower.contains("invalid_credential") ||
                msgLower.contains("malformed_google_id_token") -> AuthErrorInfo(
                code = "invalid_google_credential",
                messageEn = "Could not verify Google credential. Please select your account again.",
                messageBn = "Google অ্যাকাউন্ট যাচাই করা যায়নি। অনুগ্রহ করে আবার চেষ্টা করুন।"
            )
            msgLower.contains("firebase_not_configured") || msgLower.contains("web_client_id_missing") -> AuthErrorInfo(
                code = "firebase_not_configured",
                messageEn = "Firebase configuration (google-services.json) is required before live sign-in.",
                messageBn = "লাইভ Google সাইন-ইনের জন্য Firebase কনফিগারেশন (google-services.json) প্রয়োজন।"
            )
            msgLower.contains("no credential") || msgLower.contains("nocredential") -> AuthErrorInfo(
                code = "no_google_account",
                messageEn = "No Google account found on this device. Add a Google account in Android Settings.",
                messageBn = "ডিভাইসে কোনো Google অ্যাকাউন্ট পাওয়া যায়নি।"
            )
            else -> AuthErrorInfo(
                code = "auth_failed",
                messageEn = "Sign-in failed (${error.javaClass.simpleName}). Please try again.",
                messageBn = "সাইন-ইন সম্পন্ন হয়নি। অনুগ্রহ করে আবার চেষ্টা করুন।"
            )
        }
    }

    private fun resolveStringResource(context: Context, name: String): String? {
        return runCatching {
            val resId = context.resources.getIdentifier(name, "string", context.packageName)
            if (resId == 0) null else context.getString(resId).trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }
}
