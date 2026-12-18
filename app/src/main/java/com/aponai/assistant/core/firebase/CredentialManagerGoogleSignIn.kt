package com.aponai.assistant.core.firebase

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import kotlinx.coroutines.CancellationException
import java.security.MessageDigest
import java.util.UUID

/**
 * Google Sign-In credential broker using Android Credential Manager + Google Identity Services.
 * Supports Google accounts ONLY (never Email/Password, Phone OTP, or Anonymous).
 */
class CredentialManagerGoogleSignIn(
    private val context: Context
) {
    private val appContext = context.applicationContext

    suspend fun requestGoogleIdToken(activity: Activity): Result<String> {
        val webClientId = FirebaseInitializer.resolveWebClientId(appContext)
            ?: return Result.failure(IllegalStateException("firebase_not_configured: web_client_id_missing"))

        val credentialManager = CredentialManager.create(activity)
        val rawNonce = UUID.randomUUID().toString()
        val hashedNonce = sha256Hex(rawNonce)

        // First try authorized accounts for fast returning-user selection; fallback to all accounts.
        val firstTry = queryCredential(
            credentialManager = credentialManager,
            activity = activity,
            webClientId = webClientId,
            hashedNonce = hashedNonce,
            authorizedOnly = true
        )
        if (firstTry.isSuccess) return firstTry

        val err = firstTry.exceptionOrNull()
        if (err is GetCredentialCancellationException) {
            return Result.failure(err)
        }
        if (err !is NoCredentialException) {
            return firstTry
        }

        return queryCredential(
            credentialManager = credentialManager,
            activity = activity,
            webClientId = webClientId,
            hashedNonce = hashedNonce,
            authorizedOnly = false
        )
    }

    suspend fun clearCredentialStateSafely() {
        runCatching {
            CredentialManager.create(appContext).clearCredentialState(ClearCredentialStateRequest())
        }
    }

    private suspend fun queryCredential(
        credentialManager: CredentialManager,
        activity: Activity,
        webClientId: String,
        hashedNonce: String,
        authorizedOnly: Boolean
    ): Result<String> {
        return try {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(authorizedOnly)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(authorizedOnly)
                .setNonce(hashedNonce)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val result = credentialManager.getCredential(
                request = request,
                context = activity
            )
            val credential = result.credential
            if (credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                return Result.failure(IllegalStateException("invalid_credential_type"))
            }
            val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
            FirebaseInitializer.validateGoogleIdToken(googleCred.idToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GoogleIdTokenParsingException) {
            Result.failure(IllegalArgumentException("malformed_google_id_token", e))
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun sha256Hex(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
