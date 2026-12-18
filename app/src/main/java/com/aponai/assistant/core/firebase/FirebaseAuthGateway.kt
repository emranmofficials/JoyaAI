package com.aponai.assistant.core.firebase

import android.content.Context
import com.aponai.assistant.data.AppLogger
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

/**
 * Firebase Authentication gateway restricted strictly to Google Sign-In credentials.
 * Safely checks FirebaseApp availability so unconfigured local builds never crash.
 */
class FirebaseAuthGateway(
    context: Context,
    private val credentialBroker: CredentialManagerGoogleSignIn? = null
) : AuthGateway {

    private val appContext = context.applicationContext

    private fun resolveAuth(): FirebaseAuth? {
        if (FirebaseApp.getApps(appContext).isEmpty()) return null
        return runCatching { FirebaseAuth.getInstance() }.getOrNull()
    }

    override fun currentUser(): AuthenticatedUser? {
        return resolveAuth()?.currentUser?.toDomain()
    }

    override fun authStateFlow(): Flow<AuthenticatedUser?> {
        val auth = resolveAuth() ?: return flowOf(null)
        return callbackFlow {
            val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                trySend(firebaseAuth.currentUser?.toDomain())
            }
            auth.addAuthStateListener(listener)
            trySend(auth.currentUser?.toDomain())
            awaitClose { auth.removeAuthStateListener(listener) }
        }
    }

    override suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthenticatedUser> {
        val validToken = FirebaseInitializer.validateGoogleIdToken(idToken).getOrElse {
            return Result.failure(it)
        }
        val auth = resolveAuth()
            ?: return Result.failure(IllegalStateException("firebase_not_configured"))

        return try {
            val credential = GoogleAuthProvider.getCredential(validToken, null)
            val result = auth.signInWithCredential(credential).await()
            val user = result.user ?: return Result.failure(IllegalStateException("missing_firebase_user"))
            AppLogger.i("Auth", "Google authentication succeeded")
            Result.success(user.toDomain())
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppLogger.w("Auth", "Firebase credential sign-in failed: ${t.javaClass.simpleName}")
            Result.failure(t)
        }
    }

    override suspend fun reloadAndValidateCurrentUser(): Result<AuthenticatedUser?> {
        val auth = resolveAuth() ?: return Result.success(null)
        val user = auth.currentUser ?: return Result.success(null)
        return try {
            user.reload().await()
            user.getIdToken(false).await()
            Result.success(auth.currentUser?.toDomain())
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthInvalidUserException) {
            // Deleted, disabled, or revoked session -> sign out cleanly so user can re-auth.
            runCatching { auth.signOut() }
            Result.failure(e)
        } catch (t: Throwable) {
            val lower = t.message.orEmpty().lowercase()
            if (lower.contains("network")) {
                // Keep cached local authenticated session when temporarily offline.
                Result.success(user.toDomain())
            } else {
                Result.failure(t)
            }
        }
    }

    override suspend fun signOut() {
        runCatching { resolveAuth()?.signOut() }
        credentialBroker?.clearCredentialStateSafely()
        AppLogger.i("Auth", "User signed out securely")
    }

    private fun FirebaseUser.toDomain(): AuthenticatedUser {
        return AuthenticatedUser(
            uid = uid,
            displayName = displayName?.takeIf { it.isNotBlank() },
            email = email?.takeIf { it.isNotBlank() },
            photoUrl = photoUrl?.toString()?.takeIf { it.isNotBlank() },
            emailVerified = isEmailVerified
        )
    }
}
