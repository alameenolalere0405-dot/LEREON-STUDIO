package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.auth.OtpPurpose
import com.example.data.local.SettingsDataStore
import com.example.ui.CodeStudioScreen
import com.example.ui.CodeStudioViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.AuthUiState
import com.example.ui.auth.AuthViewModel
import com.example.ui.components.FuturisticLoadingScreen
import com.example.ui.components.PermissionsPromptDialog
import com.example.util.configureAppCheck
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Install Firebase App Check before any Firebase AI or Firestore SDK calls
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        val databaseId = getString(R.string.firestore_database_id)
        val settingsDataStore = SettingsDataStore(applicationContext)

        setContent {
            val authViewModel: AuthViewModel = viewModel(
                factory = AuthViewModel.Factory(application, databaseId)
            )
            val authState by authViewModel.authState.collectAsStateWithLifecycle()
            val settingsState by settingsDataStore.settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val coroutineScope = rememberCoroutineScope()
            var showPermissionsPrompt by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                authViewModel.attemptSilentSignIn(this@MainActivity)
            }

            LaunchedEffect(settingsState?.hasCompletedPermissionsPrompt, authState) {
                val loaded = settingsState
                if (loaded != null && !loaded.hasCompletedPermissionsPrompt && authState is AuthUiState.SignedIn) {
                    showPermissionsPrompt = true
                } else if (authState !is AuthUiState.SignedIn) {
                    showPermissionsPrompt = false
                }
            }

            when (val currentAuth = authState) {
                is AuthUiState.Loading -> {
                    FuturisticLoadingScreen(settings = settingsState)
                }

                is AuthUiState.SignedOut -> {
                    AuthScreen(
                        isBusy = currentAuth.isBusy,
                        errorMessage = currentAuth.errorMessage,
                        resetStatusMessage = currentAuth.resetStatusMessage,
                        isResetSuccess = currentAuth.isResetSuccess,
                        otpChallenge = currentAuth.otpChallenge,
                        otpVerifiedEmail = currentAuth.otpVerifiedEmail,
                        otpMailerMissingHint = currentAuth.otpMailerMissingHint,
                        githubModalOpen = currentAuth.githubModalOpen,
                        githubDeviceChallenge = currentAuth.githubDeviceChallenge,
                        isGitHubPolling = currentAuth.isGitHubPolling,
                        githubMissingClientIdHint = currentAuth.githubMissingClientIdHint,
                        savedSettings = settingsState,
                        onGoogleSignIn = { authViewModel.signInWithGoogle(this@MainActivity) },
                        onGitHubSignIn = { authViewModel.signInWithGitHub(this@MainActivity) },
                        onOpenGitHubModal = { authViewModel.openGitHubAuthModal() },
                        onCloseGitHubModal = { authViewModel.closeGitHubAuthModal() },
                        onStartGitHubDeviceFlow = { clientId -> authViewModel.startGitHubDeviceFlow(clientId) },
                        onSignInWithGitHubPat = { pat -> authViewModel.signInWithGitHubPat(pat) },
                        onEmailSignIn = { email, password -> authViewModel.signInWithEmail(email, password) },
                        onEmailRegister = { name, email, password -> authViewModel.registerWithEmail(name, email, password) },
                        onRequestOtp = { email, purpose -> authViewModel.requestBrandedOtp(email, purpose) },
                        onVerifyOtp = { email, purpose, code -> authViewModel.verifyBrandedOtp(email, purpose, code) },
                        onCompleteOtpRecoveryWorkspaceSignIn = { email -> authViewModel.completeOtpRecoveryWorkspaceSignIn(email) },
                        onSaveOtpMailerConfig = { provider, resendKey, fromEmail, svc, tpl, pubKey, ghClientId ->
                            authViewModel.saveOtpMailerAndGitHubConfig(
                                mailerProvider = provider,
                                resendApiKey = resendKey,
                                fromEmail = fromEmail,
                                emailJsServiceId = svc,
                                emailJsTemplateId = tpl,
                                emailJsPublicKey = pubKey,
                                githubOAuthClientId = ghClientId
                            )
                        },
                        onClearResetStatus = { authViewModel.clearResetStatus() }
                    )
                }

                is AuthUiState.SignedIn -> {
                    key(currentAuth.uid) {
                        val studioViewModel: CodeStudioViewModel = viewModel(
                            key = currentAuth.uid,
                            factory = CodeStudioViewModel.Factory(application, databaseId)
                        )
                        LaunchedEffect(
                            currentAuth.uid,
                            currentAuth.displayName,
                            currentAuth.email,
                            currentAuth.photoUrl,
                            currentAuth.isEmailVerified,
                            currentAuth.authProvider,
                            currentAuth.isFirebaseBacked
                        ) {
                            studioViewModel.bindSignedInUser(
                                uid = currentAuth.uid,
                                displayName = currentAuth.displayName,
                                email = currentAuth.email,
                                isEmailVerified = currentAuth.isEmailVerified,
                                authProvider = currentAuth.authProvider,
                                isFirebaseBacked = currentAuth.isFirebaseBacked
                            )
                        }
                        CodeStudioScreen(
                            viewModel = studioViewModel,
                            signedInName = currentAuth.displayName,
                            signedInEmail = currentAuth.email,
                            signedInPhotoUrl = currentAuth.photoUrl,
                            isEmailVerified = currentAuth.isEmailVerified,
                            profileSyncError = currentAuth.profileSyncError,
                            onRetryProfileSync = { authViewModel.retryProfileSync() },
                            onDismissProfileSyncError = { authViewModel.dismissProfileSyncError() },
                            onSignOut = { authViewModel.signOut(this@MainActivity) },
                            onSendPasswordReset = { email ->
                                authViewModel.requestBrandedOtp(
                                    email = email,
                                    purpose = OtpPurpose.PASSWORD_RESET,
                                    recipientName = currentAuth.displayName
                                )
                            },
                            onSendVerificationEmail = { cb -> authViewModel.sendBrandedVerificationOtp(cb) },
                            signedInOtpChallenge = currentAuth.signedInOtpChallenge,
                            signedInOtpVerifiedForReset = currentAuth.signedInOtpVerifiedForReset,
                            onVerifySignedInOtp = { email, purpose, code, cb ->
                                authViewModel.verifyBrandedOtp(email, purpose, code, cb)
                            },
                            onUpdateSignedInPassword = { newPass, cb ->
                                authViewModel.updateSignedInPassword(newPass, cb)
                            },
                            onDeleteAccount = { cb -> authViewModel.deleteOwnAccount(this@MainActivity, cb) },
                            onOpenPermissionsPrompt = { showPermissionsPrompt = true }
                        )
                    }
                }
            }

            if (showPermissionsPrompt && authState is AuthUiState.SignedIn) {
                PermissionsPromptDialog(
                    onCompleted = {
                        showPermissionsPrompt = false
                        coroutineScope.launch {
                            settingsDataStore.setPermissionsPromptCompleted(true)
                        }
                    }
                )
            }
        }
    }
}
