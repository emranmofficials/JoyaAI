package com.aponai.assistant.features.auth

import android.app.Activity
import com.aponai.assistant.core.firebase.AuthErrorInfo
import com.aponai.assistant.core.firebase.AuthGateway
import com.aponai.assistant.core.firebase.AuthState
import com.aponai.assistant.core.firebase.AuthenticatedUser
import com.aponai.assistant.core.firebase.CloudUserRepository
import com.aponai.assistant.core.firebase.CredentialManagerGoogleSignIn
import com.aponai.assistant.core.firebase.FirebaseConfigStatus
import com.aponai.assistant.core.firebase.FirebaseInitializer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates Apon AI Google-only authentication state transitions:
 * UnconfiguredLocalMode / SignedOut <-> SigningIn -> AuthenticatedNeedsOnboarding | AuthenticatedReady.
 * SDK-agnostic so every flow is fully testable in JVM unit tests without live credentials.
 */
class AuthSessionManager(
    private val configStatusProvider: () -> FirebaseConfigStatus,
    private val authGateway: AuthGateway,
    private val userRepository: CloudUserRepository,
    private val credentialBroker: CredentialManagerGoogleSignIn? = null,
    private val scope: CoroutineScope
) {
    private val _authState = MutableStateFlow<AuthState>(AuthState.Checking)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _localContinueOverride = MutableStateFlow(false)
    val localContinueOverride: StateFlow<Boolean> = _localContinueOverride.asStateFlow()

    val configStatus: FirebaseConfigStatus
        get() = configStatusProvider()

    fun refreshSession() {
        scope.launch {
            refreshSessionSuspend()
        }
    }

    suspend fun refreshSessionSuspend() {
        val status = configStatusProvider()
        if (!status.isLiveFirebaseReady) {
            _authState.value = AuthState.UnconfiguredLocalMode(status.missingItems)
            return
        }

        _authState.value = AuthState.Checking
        val validatedResult = authGateway.reloadAndValidateCurrentUser()
        val user = validatedResult.getOrElse { err ->
            val info = FirebaseInitializer.mapAuthFailure(err)
            _authState.value = AuthState.Error(info, hasRecoverableLocalMode = true)
            return
        }
        if (user == null) {
            _authState.value = AuthState.SignedOut
            return
        }
        loadUserRootAndRoute(user)
    }

    fun startGoogleSignIn(activity: Activity) {
        val status = configStatusProvider()
        if (!status.isLiveFirebaseReady || credentialBroker == null) {
            _authState.value = AuthState.UnconfiguredLocalMode(status.missingItems)
            return
        }
        if (_authState.value is AuthState.SigningIn) return

        scope.launch {
            _authState.value = AuthState.SigningIn
            val tokenResult = credentialBroker.requestGoogleIdToken(activity)
            val idToken = tokenResult.getOrElse { err ->
                handleFailure(err)
                return@launch
            }
            completeSignInWithGoogleToken(idToken)
        }
    }

    suspend fun completeSignInWithGoogleToken(idToken: String) {
        _authState.value = AuthState.SigningIn
        val authResult = authGateway.signInWithGoogleIdToken(idToken)
        val user = authResult.getOrElse { err ->
            handleFailure(err)
            return
        }
        loadUserRootAndRoute(user)
    }

    fun continueLocalOfflineWithoutFirebase() {
        _localContinueOverride.value = true
    }

    fun signOut() {
        scope.launch {
            signOutSuspend()
        }
    }

    suspend fun signOutSuspend() {
        try {
            authGateway.signOut()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
        val status = configStatusProvider()
        _localContinueOverride.value = false
        _authState.value = if (status.isLiveFirebaseReady) {
            AuthState.SignedOut
        } else {
            AuthState.UnconfiguredLocalMode(status.missingItems)
        }
    }

    fun resetErrorToEntry() {
        val status = configStatusProvider()
        _authState.value = if (status.isLiveFirebaseReady) {
            AuthState.SignedOut
        } else {
            AuthState.UnconfiguredLocalMode(status.missingItems)
        }
    }

    private suspend fun loadUserRootAndRoute(user: AuthenticatedUser) {
        val rootResult = userRepository.fetchOrInitializeUserRoot(user)
        val root = rootResult.getOrElse { err ->
            val info = if (err.message == "account_suspended" || err.message == "account_pending_deletion") {
                AuthErrorInfo(
                    code = err.message ?: "account_unavailable",
                    messageEn = "This account is currently disabled or pending deletion.",
                    messageBn = "এই অ্যাকাউন্টটি বর্তমানে নিষ্ক্রিয় বা মুছে ফেলার প্রক্রিয়ায় রয়েছে।",
                    isDisabledOrDeletedAccount = true
                )
            } else {
                FirebaseInitializer.mapAuthFailure(err)
            }
            _authState.value = AuthState.Error(info, hasRecoverableLocalMode = true)
            return
        }

        _authState.value = if (root.onboardingCompleted) {
            AuthState.AuthenticatedReady(user = user, root = root)
        } else {
            AuthState.AuthenticatedNeedsOnboarding(user = user, root = root)
        }
    }

    private fun handleFailure(err: Throwable) {
        if (err is CancellationException) throw err
        val info = FirebaseInitializer.mapAuthFailure(err)
        if (info.isCancellation) {
            val status = configStatusProvider()
            _authState.value = if (status.isLiveFirebaseReady) {
                AuthState.SignedOut
            } else {
                AuthState.UnconfiguredLocalMode(status.missingItems)
            }
        } else {
            _authState.value = AuthState.Error(info, hasRecoverableLocalMode = true)
        }
    }
}
