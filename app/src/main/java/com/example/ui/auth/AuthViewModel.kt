package com.example.ui.auth

import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.auth.EmailOtpService
import com.example.auth.GitHubAuthService
import com.example.auth.GitHubDeviceCodeChallenge
import com.example.auth.GitHubSignedInSession
import com.example.auth.OtpChallengeSummary
import com.example.auth.OtpMailerNotConfiguredException
import com.example.auth.OtpPurpose
import com.example.auth.OtpVault
import com.example.auth.OtpVerifyResult
import com.example.data.local.SettingsDataStore
import com.example.data.repository.CloudSyncRepository
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthCredential
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

sealed interface AuthUiState {
    data object Loading : AuthUiState
    data class SignedOut(
        val errorMessage: String? = null,
        val isBusy: Boolean = false,
        val resetStatusMessage: String? = null,
        val isResetSuccess: Boolean = false,
        val otpChallenge: OtpChallengeSummary? = null,
        val otpVerifiedEmail: String? = null,
        val otpVerifiedPurpose: OtpPurpose? = null,
        val otpMailerMissingHint: Boolean = false,
        val githubModalOpen: Boolean = false,
        val githubDeviceChallenge: GitHubDeviceCodeChallenge? = null,
        val isGitHubPolling: Boolean = false,
        val githubMissingClientIdHint: Boolean = false
    ) : AuthUiState

    data class SignedIn(
        val uid: String,
        val displayName: String,
        val email: String,
        val photoUrl: String = "",
        val isEmailVerified: Boolean,
        val authProvider: String,
        val isFirebaseBacked: Boolean = true,
        val profileSyncError: String? = null,
        val signedInOtpChallenge: OtpChallengeSummary? = null,
        val signedInOtpVerifiedForReset: Boolean = false
    ) : AuthUiState
}

class AuthViewModel(
    application: Application,
    private val cloudSyncRepository: CloudSyncRepository,
    private val settingsDataStore: SettingsDataStore
) : AndroidViewModel(application) {

    private val _authState = MutableStateFlow<AuthUiState>(AuthUiState.Loading)
    val authState: StateFlow<AuthUiState> = _authState.asStateFlow()

    private var silentSignInAttempted = false
    private var githubPollingJob: Job? = null

    init {
        viewModelScope.launch {
            checkPendingOAuthResult()
        }
        viewModelScope.launch {
            observeFirebaseUser().collect { user ->
                val savedSettings = try {
                    settingsDataStore.settingsFlow.first()
                } catch (_: Exception) {
                    null
                }

                if (user != null) {
                    val provider = detectAuthProvider(user)
                    val userEmail = user.email.orEmpty()
                    val resolvedPhoto = user.photoUrl?.toString().orEmpty()
                        .ifBlank { if (provider == "github") savedSettings?.githubAvatarUrl.orEmpty() else "" }
                    val resolvedDisplayName = user.displayName?.takeIf { it.isNotBlank() }
                        ?: if (provider == "github") {
                            savedSettings?.githubUsername?.takeIf { it.isNotBlank() }
                                ?: userEmail.substringBefore("@").ifBlank { "GitHub Developer" }
                        } else {
                            userEmail.substringBefore("@").ifBlank { "Lereon Developer" }
                        }
                    val otpVerified = userEmail.isNotBlank() &&
                        savedSettings?.otpVerifiedEmail?.equals(userEmail, ignoreCase = true) == true
                    val currentSignedIn = _authState.value as? AuthUiState.SignedIn
                    _authState.value = AuthUiState.SignedIn(
                        uid = user.uid,
                        displayName = resolvedDisplayName,
                        email = userEmail,
                        photoUrl = resolvedPhoto,
                        isEmailVerified = user.isEmailVerified || otpVerified,
                        authProvider = provider,
                        isFirebaseBacked = true,
                        profileSyncError = currentSignedIn?.takeIf { it.uid == user.uid }?.profileSyncError,
                        signedInOtpChallenge = currentSignedIn?.signedInOtpChallenge,
                        signedInOtpVerifiedForReset = currentSignedIn?.signedInOtpVerifiedForReset ?: false
                    )
                    settingsDataStore.updateLastAuthProvider(provider)
                    val upsertRes = cloudSyncRepository.upsertUserProfile(
                        user = user,
                        authProvider = provider,
                        githubUsername = savedSettings?.githubUsername.orEmpty()
                    )
                    val currAfterUpsert = _authState.value as? AuthUiState.SignedIn
                    if (currAfterUpsert != null && currAfterUpsert.uid == user.uid) {
                        _authState.value = currAfterUpsert.copy(
                            profileSyncError = upsertRes.exceptionOrNull()?.let { err ->
                                "Firestore profile save failed: ${err.localizedMessage ?: err.javaClass.simpleName}"
                            }
                        )
                    }
                } else {
                    val localUid = savedSettings?.activeWorkspaceSessionUid.orEmpty()
                    if (localUid.isNotBlank()) {
                        val localProvider = savedSettings?.activeWorkspaceSessionProvider.orEmpty().ifBlank { "github" }
                        val localEmail = savedSettings?.activeWorkspaceSessionEmail.orEmpty()
                        val localName = savedSettings?.activeWorkspaceSessionName.orEmpty()
                            .ifBlank { localEmail.substringBefore("@").ifBlank { "Lereon Developer" } }
                        val localAvatar = if (localProvider == "github") savedSettings?.githubAvatarUrl.orEmpty() else ""
                        _authState.value = AuthUiState.SignedIn(
                            uid = localUid,
                            displayName = localName,
                            email = localEmail,
                            photoUrl = localAvatar,
                            isEmailVerified = true,
                            authProvider = localProvider,
                            isFirebaseBacked = false
                        )
                    } else if (_authState.value !is AuthUiState.SignedOut) {
                        _authState.value = AuthUiState.SignedOut()
                    }
                }
            }
        }
    }

    private suspend fun checkPendingOAuthResult() {
        val pendingTask = Firebase.auth.pendingAuthResult ?: return
        try {
            val result = pendingTask.await()
            handleGitHubAuthResult(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            updateSignedOut {
                it.copy(
                    isBusy = false,
                    errorMessage = e.localizedMessage ?: "GitHub sign-in failed while resuming OAuth flow."
                )
            }
        }
    }

    private fun detectAuthProvider(user: com.google.firebase.auth.FirebaseUser): String {
        val ids = user.providerData.map { it.providerId }
        return when {
            ids.contains("github.com") -> "github"
            ids.contains("password") -> "email"
            else -> "google"
        }
    }

    private fun observeFirebaseUser() = callbackFlow {
        val auth = Firebase.auth
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        trySend(auth.currentUser)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    private fun resolveWebClientId(context: Context): String? {
        val resId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        )
        return if (resId != 0) context.getString(resId).takeIf { it.isNotBlank() } else null
    }

    private inline fun updateSignedOut(transform: (AuthUiState.SignedOut) -> AuthUiState.SignedOut) {
        val curr = _authState.value as? AuthUiState.SignedOut ?: AuthUiState.SignedOut()
        _authState.value = transform(curr)
    }

    fun attemptSilentSignIn(activityContext: Context) {
        if (silentSignInAttempted || Firebase.auth.currentUser != null) return
        silentSignInAttempted = true

        viewModelScope.launch {
            val saved = try {
                settingsDataStore.settingsFlow.first()
            } catch (_: Exception) {
                null
            }
            if (!saved?.activeWorkspaceSessionUid.isNullOrBlank()) {
                return@launch
            }

            val webClientId = resolveWebClientId(activityContext)
            if (webClientId == null) {
                _authState.value = AuthUiState.SignedOut()
                return@launch
            }

            try {
                val credentialManager = CredentialManager.create(activityContext)
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(true)
                    .setServerClientId(webClientId)
                    .setAutoSelectEnabled(true)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()

                val result = credentialManager.getCredential(activityContext, request)
                handleGoogleCredential(result.credential)
            } catch (e: CancellationException) {
                throw e
            } catch (_: NoCredentialException) {
                if (Firebase.auth.currentUser == null && _authState.value !is AuthUiState.SignedIn) {
                    _authState.value = AuthUiState.SignedOut()
                }
            } catch (_: GetCredentialCancellationException) {
                if (Firebase.auth.currentUser == null && _authState.value !is AuthUiState.SignedIn) {
                    _authState.value = AuthUiState.SignedOut()
                }
            } catch (_: Exception) {
                if (Firebase.auth.currentUser == null && _authState.value !is AuthUiState.SignedIn) {
                    _authState.value = AuthUiState.SignedOut()
                }
            }
        }
    }

    fun signInWithGoogle(activityContext: Context) {
        val webClientId = resolveWebClientId(activityContext)
        if (webClientId == null) {
            updateSignedOut {
                it.copy(errorMessage = "Google OAuth configuration (default_web_client_id) is missing.")
            }
            return
        }

        viewModelScope.launch {
            updateSignedOut { it.copy(isBusy = true, errorMessage = null) }
            try {
                val credentialManager = CredentialManager.create(activityContext)
                val signInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInOption)
                    .build()

                val result = credentialManager.getCredential(activityContext, request)
                handleGoogleCredential(result.credential)
            } catch (e: CancellationException) {
                throw e
            } catch (_: GetCredentialCancellationException) {
                updateSignedOut { it.copy(isBusy = false, errorMessage = null) }
            } catch (e: Exception) {
                updateSignedOut {
                    it.copy(
                        isBusy = false,
                        errorMessage = e.localizedMessage ?: "Google Sign-In failed. Please try again."
                    )
                }
            }
        }
    }

    // ==================== Firebase GitHub OAuth & Device/PAT Fallback ====================

    fun signInWithGitHub(activity: Activity) {
        viewModelScope.launch {
            updateSignedOut { it.copy(isBusy = true, errorMessage = null) }
            try {
                val pending = Firebase.auth.pendingAuthResult
                val authResult = if (pending != null) {
                    pending.await()
                } else {
                    val provider = OAuthProvider.newBuilder("github.com")
                        .setScopes(listOf("read:user", "user:email"))
                        .build()
                    Firebase.auth.startActivityForSignInWithProvider(activity, provider).await()
                }
                handleGitHubAuthResult(authResult)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val raw = e.localizedMessage ?: "GitHub sign-in failed. Please try again."
                val message = when {
                    raw.contains("canceled", ignoreCase = true) ||
                        raw.contains("cancelled", ignoreCase = true) -> null
                    raw.contains("account-exists-with-different-credential", ignoreCase = true) ->
                        "An account already exists with this email using another sign-in method (such as Google or Email). Sign in with that method first."
                    else -> raw
                }
                updateSignedOut { it.copy(isBusy = false, errorMessage = message) }
            }
        }
    }

    private suspend fun handleGitHubAuthResult(authResult: AuthResult) {
        val user = authResult.user
        if (user == null) {
            updateSignedOut {
                it.copy(isBusy = false, errorMessage = "GitHub authentication completed without a Firebase user session.")
            }
            return
        }

        val savedSettings = try {
            settingsDataStore.settingsFlow.first()
        } catch (_: Exception) {
            null
        }
        val profileMap = authResult.additionalUserInfo?.profile
        val ghUsername = authResult.additionalUserInfo?.username.orEmpty()
            .ifBlank { (profileMap?.get("login") as? String).orEmpty() }
            .ifBlank { savedSettings?.githubUsername.orEmpty() }
        val ghToken = (authResult.credential as? OAuthCredential)?.accessToken.orEmpty()
        val photoUrl = user.photoUrl?.toString().orEmpty()
            .ifBlank { (profileMap?.get("avatar_url") as? String).orEmpty() }
        val resolvedName = user.displayName?.takeIf { it.isNotBlank() }
            ?: (profileMap?.get("name") as? String)?.takeIf { it.isNotBlank() }
            ?: ghUsername.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@").orEmpty().ifBlank { "GitHub Developer" }

        settingsDataStore.clearWorkspaceSession()
        if (ghToken.isNotBlank() || ghUsername.isNotBlank() || photoUrl.isNotBlank()) {
            settingsDataStore.updateGitHubAccount(
                token = ghToken.ifBlank { savedSettings?.githubAccessToken.orEmpty() },
                username = ghUsername,
                avatarUrl = photoUrl.ifBlank { savedSettings?.githubAvatarUrl.orEmpty() }
            )
        }
        settingsDataStore.updateLastAuthProvider("github")

        val upsertRes = cloudSyncRepository.upsertUserProfile(
            user = user,
            authProvider = "github",
            githubUsername = ghUsername
        )
        val syncError = upsertRes.exceptionOrNull()?.let { err ->
            "Signed in, but Firestore profile save failed: ${err.localizedMessage ?: err.javaClass.simpleName}"
        }

        _authState.value = AuthUiState.SignedIn(
            uid = user.uid,
            displayName = resolvedName,
            email = user.email.orEmpty(),
            photoUrl = photoUrl,
            isEmailVerified = user.isEmailVerified,
            authProvider = "github",
            isFirebaseBacked = true,
            profileSyncError = syncError
        )
    }

    fun retryProfileSync() {
        val current = _authState.value as? AuthUiState.SignedIn ?: return
        val user = Firebase.auth.currentUser ?: return
        viewModelScope.launch {
            val saved = try {
                settingsDataStore.settingsFlow.first()
            } catch (_: Exception) {
                null
            }
            val upsertRes = cloudSyncRepository.upsertUserProfile(
                user = user,
                authProvider = current.authProvider,
                githubUsername = saved?.githubUsername.orEmpty()
            )
            val updated = _authState.value as? AuthUiState.SignedIn ?: return@launch
            _authState.value = updated.copy(
                profileSyncError = upsertRes.exceptionOrNull()?.let { err ->
                    "Firestore profile save failed: ${err.localizedMessage ?: err.javaClass.simpleName}"
                }
            )
        }
    }

    fun dismissProfileSyncError() {
        val current = _authState.value as? AuthUiState.SignedIn ?: return
        _authState.value = current.copy(profileSyncError = null)
    }

    // ==================== GitHub Device Flow & PAT Authentication ====================

    fun openGitHubAuthModal() {
        updateSignedOut {
            it.copy(
                githubModalOpen = true,
                errorMessage = null,
                githubMissingClientIdHint = false
            )
        }
    }

    fun closeGitHubAuthModal() {
        githubPollingJob?.cancel()
        githubPollingJob = null
        updateSignedOut {
            it.copy(
                githubModalOpen = false,
                githubDeviceChallenge = null,
                isGitHubPolling = false,
                githubMissingClientIdHint = false
            )
        }
    }

    fun startGitHubDeviceFlow(overrideClientId: String = "") {
        githubPollingJob?.cancel()
        githubPollingJob = viewModelScope.launch {
            updateSignedOut {
                it.copy(
                    isBusy = true,
                    errorMessage = null,
                    githubModalOpen = true,
                    githubMissingClientIdHint = false
                )
            }
            try {
                val settings = try { settingsDataStore.settingsFlow.first() } catch (_: Exception) { null }
                val cleanOverride = overrideClientId.trim()
                if (cleanOverride.isNotBlank() && settings != null) {
                    settingsDataStore.updateOtpMailerConfig(
                        mailerProvider = settings.otpMailerProvider,
                        resendApiKey = settings.resendApiKey,
                        fromEmail = settings.otpFromEmail,
                        emailJsServiceId = settings.emailJsServiceId,
                        emailJsTemplateId = settings.emailJsTemplateId,
                        emailJsPublicKey = settings.emailJsPublicKey,
                        githubOAuthClientId = cleanOverride
                    )
                }
                val clientId = cleanOverride.ifBlank { GitHubAuthService.resolveClientId(settings) }
                if (clientId.isBlank()) {
                    updateSignedOut {
                        it.copy(
                            isBusy = false,
                            isGitHubPolling = false,
                            githubMissingClientIdHint = true,
                            resetStatusMessage = "Enter a GitHub OAuth Client ID (with Device Flow enabled) or use the PAT tab to sign in right away.",
                            isResetSuccess = false
                        )
                    }
                    return@launch
                }

                val challengeRes = GitHubAuthService.requestDeviceCode(clientId)
                challengeRes.onSuccess { challenge ->
                    updateSignedOut {
                        it.copy(
                            isBusy = false,
                            githubDeviceChallenge = challenge,
                            isGitHubPolling = true,
                            githubMissingClientIdHint = false,
                            resetStatusMessage = "Enter code ${challenge.userCode} at github.com/login/device to finish signing in.",
                            isResetSuccess = true
                        )
                    }
                    val pollRes = GitHubAuthService.pollForAccessToken(clientId, challenge)
                    pollRes.onSuccess { session ->
                        completeGitHubSessionSignIn(session)
                    }.onFailure { err ->
                        updateSignedOut {
                            it.copy(
                                isBusy = false,
                                isGitHubPolling = false,
                                resetStatusMessage = err.localizedMessage ?: "GitHub authorization did not complete.",
                                isResetSuccess = false
                            )
                        }
                    }
                }.onFailure { err ->
                    updateSignedOut {
                        it.copy(
                            isBusy = false,
                            isGitHubPolling = false,
                            resetStatusMessage = err.localizedMessage ?: "Could not start GitHub Device Flow.",
                            isResetSuccess = false
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun signInWithGitHubPat(token: String) {
        val clean = token.trim()
        if (clean.isBlank()) {
            updateSignedOut {
                it.copy(
                    resetStatusMessage = "Paste a valid GitHub Personal Access Token.",
                    isResetSuccess = false
                )
            }
            return
        }
        githubPollingJob?.cancel()
        viewModelScope.launch {
            updateSignedOut { it.copy(isBusy = true, errorMessage = null) }
            val result = GitHubAuthService.verifyTokenAndLoadSession(clean)
            result.onSuccess { session ->
                completeGitHubSessionSignIn(session)
            }.onFailure { err ->
                updateSignedOut {
                    it.copy(
                        isBusy = false,
                        resetStatusMessage = err.localizedMessage ?: "GitHub token verification failed.",
                        isResetSuccess = false
                    )
                }
            }
        }
    }

    private suspend fun completeGitHubSessionSignIn(session: GitHubSignedInSession) {
        val uid = "github:${session.profile.login}"
        val displayName = session.profile.name.ifBlank { session.profile.login }
        settingsDataStore.updateGitHubAccount(
            token = session.accessToken,
            username = session.profile.login,
            avatarUrl = session.profile.avatarUrl
        )
        settingsDataStore.saveWorkspaceSession(
            uid = uid,
            displayName = displayName,
            email = session.email,
            provider = "github"
        )
        _authState.value = AuthUiState.SignedIn(
            uid = uid,
            displayName = displayName,
            email = session.email,
            photoUrl = session.profile.avatarUrl,
            isEmailVerified = true,
            authProvider = "github",
            isFirebaseBacked = false
        )
    }

    // ==================== Branded Lereon Studio 6-Digit OTP & Email Auth ====================

    fun requestBrandedOtp(
        email: String,
        purpose: OtpPurpose,
        recipientName: String = "",
        onResult: ((Result<String>) -> Unit)? = null
    ) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            val msg = "Please enter a valid email address."
            updateSignedOut { it.copy(resetStatusMessage = msg, isResetSuccess = false) }
            onResult?.invoke(Result.failure(IllegalArgumentException(msg)))
            return
        }

        viewModelScope.launch {
            if (_authState.value is AuthUiState.SignedOut) {
                updateSignedOut {
                    it.copy(
                        isBusy = true,
                        resetStatusMessage = null,
                        otpMailerMissingHint = false
                    )
                }
            }

            val issueResult = OtpVault.issueChallenge(
                context = getApplication(),
                email = cleanEmail,
                purpose = purpose
            )
            if (issueResult.isFailure) {
                val err = issueResult.exceptionOrNull()
                val msg = err?.localizedMessage ?: "Could not issue OTP code."
                if (_authState.value is AuthUiState.SignedOut) {
                    updateSignedOut { it.copy(isBusy = false, resetStatusMessage = msg, isResetSuccess = false) }
                }
                onResult?.invoke(Result.failure(err ?: IllegalStateException(msg)))
                return@launch
            }

            val (otpCode, summary) = issueResult.getOrThrow()
            val settings = try { settingsDataStore.settingsFlow.first() } catch (_: Exception) { null }
            val sendRes = EmailOtpService.sendOtpEmail(
                toEmail = cleanEmail,
                otpCode = otpCode,
                purpose = purpose,
                recipientName = recipientName,
                settings = settings
            )

            sendRes.onSuccess { successMsg ->
                when (val curr = _authState.value) {
                    is AuthUiState.SignedOut -> {
                        _authState.value = curr.copy(
                            isBusy = false,
                            otpChallenge = summary,
                            otpMailerMissingHint = false,
                            resetStatusMessage = successMsg,
                            isResetSuccess = true
                        )
                    }
                    is AuthUiState.SignedIn -> {
                        _authState.value = curr.copy(signedInOtpChallenge = summary)
                    }
                    AuthUiState.Loading -> Unit
                }
                onResult?.invoke(Result.success(successMsg))
            }.onFailure { err ->
                OtpVault.clearChallenge(getApplication(), cleanEmail, purpose)
                val missingMailer = err is OtpMailerNotConfiguredException
                val msg = err.localizedMessage ?: "Could not send branded OTP email."
                if (_authState.value is AuthUiState.SignedOut) {
                    updateSignedOut {
                        it.copy(
                            isBusy = false,
                            otpMailerMissingHint = missingMailer,
                            resetStatusMessage = msg,
                            isResetSuccess = false
                        )
                    }
                }
                onResult?.invoke(Result.failure(err))
            }
        }
    }

    fun verifyBrandedOtp(
        email: String,
        purpose: OtpPurpose,
        code: String,
        onResult: ((OtpVerifyResult) -> Unit)? = null
    ) {
        val cleanEmail = email.trim()
        viewModelScope.launch {
            val result = OtpVault.verifyChallenge(
                context = getApplication(),
                email = cleanEmail,
                purpose = purpose,
                candidateCode = code
            )
            when (result) {
                is OtpVerifyResult.Verified -> {
                    settingsDataStore.markEmailOtpVerified(cleanEmail)
                    when (val curr = _authState.value) {
                        is AuthUiState.SignedOut -> {
                            _authState.value = curr.copy(
                                isBusy = false,
                                otpChallenge = null,
                                otpVerifiedEmail = result.email,
                                otpVerifiedPurpose = result.purpose,
                                resetStatusMessage = "6-digit code verified for ${result.email}.",
                                isResetSuccess = true
                            )
                        }
                        is AuthUiState.SignedIn -> {
                            _authState.value = curr.copy(
                                isEmailVerified = if (purpose == OtpPurpose.VERIFY_EMAIL) true else curr.isEmailVerified,
                                signedInOtpChallenge = null,
                                signedInOtpVerifiedForReset = purpose == OtpPurpose.PASSWORD_RESET
                            )
                        }
                        AuthUiState.Loading -> Unit
                    }
                }
                is OtpVerifyResult.Failed -> {
                    when (val curr = _authState.value) {
                        is AuthUiState.SignedOut -> {
                            val updatedSummary = if (result.isExpiredOrLocked) {
                                null
                            } else {
                                curr.otpChallenge?.copy(remainingAttempts = result.remainingAttempts)
                            }
                            _authState.value = curr.copy(
                                isBusy = false,
                                otpChallenge = updatedSummary,
                                resetStatusMessage = result.reason,
                                isResetSuccess = false
                            )
                        }
                        is AuthUiState.SignedIn -> {
                            if (result.isExpiredOrLocked) {
                                _authState.value = curr.copy(signedInOtpChallenge = null)
                            } else {
                                _authState.value = curr.copy(
                                    signedInOtpChallenge = curr.signedInOtpChallenge?.copy(
                                        remainingAttempts = result.remainingAttempts
                                    )
                                )
                            }
                        }
                        AuthUiState.Loading -> Unit
                    }
                }
            }
            onResult?.invoke(result)
        }
    }

    fun updateSignedInPassword(newPassword: String, onResult: (Result<String>) -> Unit) {
        if (newPassword.length < 6) {
            onResult(Result.failure(IllegalArgumentException("Password must be at least 6 characters.")))
            return
        }
        val user = Firebase.auth.currentUser
        if (user == null) {
            onResult(Result.failure(IllegalStateException("Sign in with Email first to update your Firebase password.")))
            return
        }
        viewModelScope.launch {
            try {
                user.updatePassword(newPassword).await()
                val curr = _authState.value
                if (curr is AuthUiState.SignedIn) {
                    _authState.value = curr.copy(signedInOtpVerifiedForReset = false)
                }
                onResult(Result.success("Your Lereon Studio password has been updated."))
            } catch (e: FirebaseAuthRecentLoginRequiredException) {
                onResult(
                    Result.failure(
                        IllegalStateException("For your security, sign out and sign back in, then try updating your password.")
                    )
                )
            } catch (e: Exception) {
                onResult(Result.failure(e))
            }
        }
    }

    fun completeOtpRecoveryWorkspaceSignIn(verifiedEmail: String) {
        val clean = verifiedEmail.trim().lowercase()
        if (clean.isBlank() || !clean.contains("@")) return
        viewModelScope.launch {
            val uid = "otp:$clean"
            val name = clean.substringBefore("@").ifBlank { "Lereon Developer" }
            settingsDataStore.saveWorkspaceSession(
                uid = uid,
                displayName = name,
                email = clean,
                provider = "otp"
            )
            _authState.value = AuthUiState.SignedIn(
                uid = uid,
                displayName = name,
                email = clean,
                isEmailVerified = true,
                authProvider = "otp",
                isFirebaseBacked = false
            )
        }
    }

    fun saveOtpMailerAndGitHubConfig(
        mailerProvider: String,
        resendApiKey: String,
        fromEmail: String,
        emailJsServiceId: String,
        emailJsTemplateId: String,
        emailJsPublicKey: String,
        githubOAuthClientId: String,
        onSaved: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            settingsDataStore.updateOtpMailerConfig(
                mailerProvider = mailerProvider,
                resendApiKey = resendApiKey,
                fromEmail = fromEmail,
                emailJsServiceId = emailJsServiceId,
                emailJsTemplateId = emailJsTemplateId,
                emailJsPublicKey = emailJsPublicKey,
                githubOAuthClientId = githubOAuthClientId
            )
            if (_authState.value is AuthUiState.SignedOut) {
                updateSignedOut {
                    it.copy(
                        otpMailerMissingHint = false,
                        githubMissingClientIdHint = false,
                        resetStatusMessage = "Lereon OTP mailer & GitHub OAuth configuration saved.",
                        isResetSuccess = true
                    )
                }
            }
            onSaved?.invoke()
        }
    }

    fun signInWithEmail(email: String, password: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            updateSignedOut { it.copy(errorMessage = "Please enter a valid email address.") }
            return
        }
        if (password.length < 6) {
            updateSignedOut { it.copy(errorMessage = "Password must be at least 6 characters.") }
            return
        }

        viewModelScope.launch {
            updateSignedOut { it.copy(isBusy = true, errorMessage = null) }
            try {
                val result = Firebase.auth.signInWithEmailAndPassword(cleanEmail, password).await()
                val user = result.user
                if (user != null) {
                    val saved = try { settingsDataStore.settingsFlow.first() } catch (_: Exception) { null }
                    val otpVerified = saved?.otpVerifiedEmail?.equals(cleanEmail, ignoreCase = true) == true
                    settingsDataStore.updateLastAuthProvider("email")
                    val upsertRes = cloudSyncRepository.upsertUserProfile(
                        user = user,
                        authProvider = "email",
                        githubUsername = saved?.githubUsername.orEmpty()
                    )
                    _authState.value = AuthUiState.SignedIn(
                        uid = user.uid,
                        displayName = user.displayName?.takeIf { it.isNotBlank() }
                            ?: cleanEmail.substringBefore("@"),
                        email = user.email ?: cleanEmail,
                        photoUrl = user.photoUrl?.toString().orEmpty(),
                        isEmailVerified = user.isEmailVerified || otpVerified,
                        authProvider = "email",
                        isFirebaseBacked = true,
                        profileSyncError = upsertRes.exceptionOrNull()?.let { err ->
                            "Firestore profile save failed: ${err.localizedMessage ?: err.javaClass.simpleName}"
                        }
                    )
                } else {
                    updateSignedOut {
                        it.copy(isBusy = false, errorMessage = "Sign-in succeeded but user session was empty.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val raw = e.localizedMessage ?: "Email sign-in failed."
                val msg = if (raw.contains("operation-not-allowed", ignoreCase = true)) {
                    "Enable Email/Password sign-in in Firebase Console -> Authentication -> Sign-in method to use email login."
                } else {
                    raw
                }
                updateSignedOut { it.copy(isBusy = false, errorMessage = msg) }
            }
        }
    }

    fun registerWithEmail(displayName: String, email: String, password: String) {
        val cleanName = displayName.trim()
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            updateSignedOut { it.copy(errorMessage = "Please enter a valid email address.") }
            return
        }
        if (password.length < 6) {
            updateSignedOut { it.copy(errorMessage = "Password must be at least 6 characters.") }
            return
        }

        viewModelScope.launch {
            updateSignedOut { it.copy(isBusy = true, errorMessage = null) }
            try {
                val result = Firebase.auth.createUserWithEmailAndPassword(cleanEmail, password).await()
                val user = result.user
                if (user != null) {
                    val resolvedName = cleanName.ifBlank { cleanEmail.substringBefore("@") }
                    try {
                        val profileUpdate = UserProfileChangeRequest.Builder()
                            .setDisplayName(resolvedName)
                            .build()
                        user.updateProfile(profileUpdate).await()
                    } catch (_: Exception) {
                    }
                    val saved = try { settingsDataStore.settingsFlow.first() } catch (_: Exception) { null }
                    settingsDataStore.updateLastAuthProvider("email")
                    val upsertRes = cloudSyncRepository.upsertUserProfile(
                        user = user,
                        authProvider = "email",
                        githubUsername = saved?.githubUsername.orEmpty()
                    )

                    // Send branded Lereon Studio 6-digit OTP verification if mailer is configured
                    var issuedChallenge: OtpChallengeSummary? = null
                    val issueRes = OtpVault.issueChallenge(
                        context = getApplication(),
                        email = cleanEmail,
                        purpose = OtpPurpose.VERIFY_EMAIL
                    )
                    if (issueRes.isSuccess) {
                        val (code, summary) = issueRes.getOrThrow()
                        val sent = EmailOtpService.sendOtpEmail(
                            toEmail = cleanEmail,
                            otpCode = code,
                            purpose = OtpPurpose.VERIFY_EMAIL,
                            recipientName = resolvedName,
                            settings = saved
                        )
                        if (sent.isSuccess) {
                            issuedChallenge = summary
                        } else {
                            OtpVault.clearChallenge(getApplication(), cleanEmail, OtpPurpose.VERIFY_EMAIL)
                        }
                    }

                    _authState.value = AuthUiState.SignedIn(
                        uid = user.uid,
                        displayName = resolvedName,
                        email = user.email ?: cleanEmail,
                        photoUrl = user.photoUrl?.toString().orEmpty(),
                        isEmailVerified = user.isEmailVerified,
                        authProvider = "email",
                        isFirebaseBacked = true,
                        profileSyncError = upsertRes.exceptionOrNull()?.let { err ->
                            "Firestore profile save failed: ${err.localizedMessage ?: err.javaClass.simpleName}"
                        },
                        signedInOtpChallenge = issuedChallenge
                    )
                } else {
                    updateSignedOut {
                        it.copy(
                            isBusy = false,
                            errorMessage = "Account created but user session could not be established."
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val raw = e.localizedMessage ?: "Account creation failed."
                val msg = if (raw.contains("operation-not-allowed", ignoreCase = true)) {
                    "Enable Email/Password sign-in in Firebase Console -> Authentication -> Sign-in method first."
                } else {
                    raw
                }
                updateSignedOut { it.copy(isBusy = false, errorMessage = msg) }
            }
        }
    }

    fun sendBrandedVerificationOtp(onResult: (String) -> Unit) {
        val current = _authState.value as? AuthUiState.SignedIn
        val email = Firebase.auth.currentUser?.email ?: current?.email
        if (email.isNullOrBlank()) {
            onResult("No email address associated with this session.")
            return
        }
        requestBrandedOtp(
            email = email,
            purpose = OtpPurpose.VERIFY_EMAIL,
            recipientName = current?.displayName.orEmpty()
        ) { res ->
            res.onSuccess { onResult(it) }
                .onFailure { onResult(it.localizedMessage ?: "Could not send Lereon verification OTP.") }
        }
    }

    fun deleteOwnAccount(context: Context, onResult: (Result<Unit>) -> Unit) {
        val current = _authState.value as? AuthUiState.SignedIn
        val user = Firebase.auth.currentUser
        viewModelScope.launch {
            withContext(NonCancellable) {
                try {
                    if (user != null) {
                        cloudSyncRepository.deleteOwnCloudData(user.uid).getOrThrow()
                        user.delete().await()
                    }
                    settingsDataStore.clearWorkspaceSession()
                    if (current?.authProvider == "github") {
                        settingsDataStore.clearGitHubAccount()
                    }
                    try {
                        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
                    } catch (_: Exception) {
                    }
                    _authState.value = AuthUiState.SignedOut(
                        resetStatusMessage = "Your Lereon Studio account and workspace session have been removed.",
                        isResetSuccess = true
                    )
                    onResult(Result.success(Unit))
                } catch (e: FirebaseAuthRecentLoginRequiredException) {
                    onResult(
                        Result.failure(
                            IllegalStateException("For your security, sign out and sign back in right before deleting your account.")
                        )
                    )
                } catch (e: Exception) {
                    onResult(Result.failure(e))
                }
            }
        }
    }

    fun clearResetStatus() {
        val curr = _authState.value
        if (curr is AuthUiState.SignedOut) {
            _authState.value = curr.copy(
                resetStatusMessage = null,
                isResetSuccess = false,
                otpChallenge = null,
                otpVerifiedEmail = null,
                otpVerifiedPurpose = null,
                otpMailerMissingHint = false
            )
        }
    }

    private suspend fun handleGoogleCredential(credential: androidx.credentials.Credential) {
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
            val authResult = Firebase.auth.signInWithCredential(firebaseCredential).await()
            val user = authResult.user
            if (user != null) {
                val saved = settingsDataStore.settingsFlow.first()
                settingsDataStore.updateLastAuthProvider("google")
                val upsertRes = cloudSyncRepository.upsertUserProfile(
                    user = user,
                    authProvider = "google",
                    githubUsername = saved.githubUsername
                )
                _authState.value = AuthUiState.SignedIn(
                    uid = user.uid,
                    displayName = user.displayName ?: "Lereon Developer",
                    email = user.email ?: "",
                    photoUrl = user.photoUrl?.toString().orEmpty(),
                    isEmailVerified = user.isEmailVerified,
                    authProvider = "google",
                    isFirebaseBacked = true,
                    profileSyncError = upsertRes.exceptionOrNull()?.let { err ->
                        "Firestore profile save failed: ${err.localizedMessage ?: err.javaClass.simpleName}"
                    }
                )
            } else {
                updateSignedOut {
                    it.copy(isBusy = false, errorMessage = "Failed to verify Firebase user session.")
                }
            }
        } else {
            updateSignedOut {
                it.copy(isBusy = false, errorMessage = "Unsupported credential type returned by Google.")
            }
        }
    }

    fun signOut(context: Context) {
        githubPollingJob?.cancel()
        githubPollingJob = null
        viewModelScope.launch {
            withContext(NonCancellable) {
                try {
                    settingsDataStore.clearWorkspaceSession()
                } catch (_: Exception) {
                }
                try {
                    Firebase.auth.signOut()
                } catch (_: Exception) {
                }
                try {
                    val credentialManager = CredentialManager.create(context)
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (_: Exception) {
                }
                _authState.value = AuthUiState.SignedOut()
            }
        }
    }

    class Factory(
        private val application: Application,
        private val databaseId: String
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AuthViewModel(
                application = application,
                cloudSyncRepository = CloudSyncRepository(application, databaseId),
                settingsDataStore = SettingsDataStore(application)
            ) as T
        }
    }
}
