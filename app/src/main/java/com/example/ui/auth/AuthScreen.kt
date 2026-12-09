package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.MutableContextWrapper
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.R
import com.example.ui.theme.VmAuthTheme
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val AUTH_TAG = "Auth"
private const val SMS_RESEND_COOLDOWN_SECONDS = 60
private const val GOOGLE_SIGN_IN_TIMEOUT_MS = 90_000L

internal sealed interface GoogleSignInUiState {
    data object Idle : GoogleSignInUiState
    data object Loading : GoogleSignInUiState
    data class Error(val message: String) : GoogleSignInUiState
}

internal object GoogleAuthCoordinator {
    private val coordinatorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _uiState = MutableStateFlow<GoogleSignInUiState>(GoogleSignInUiState.Idle)
    val uiState = _uiState.asStateFlow()

    @Volatile
    var autoSignInJob: Job? = null

    @Volatile
    var interactiveSignInJob: Job? = null

    fun cancelAutoSignIn() {
        autoSignInJob?.cancel()
        autoSignInJob = null
    }

    fun markLoading() {
        _uiState.value = GoogleSignInUiState.Loading
    }

    fun markIdle() {
        _uiState.value = GoogleSignInUiState.Idle
    }

    fun markError(message: String) {
        _uiState.value = GoogleSignInUiState.Error(message)
    }

    fun launchInteractive(block: suspend () -> Unit): Job {
        interactiveSignInJob?.cancel()
        val job = coordinatorScope.launch {
            block()
        }
        interactiveSignInJob = job
        return job
    }
}

internal fun mapGoogleSignInException(error: Throwable): String {
    val msg = error.message.orEmpty()
    return when {
        error is NoCredentialException || msg.contains("NoCredential", ignoreCase = true) ->
            "No Google account was returned on this device. Make sure you are signed in to a Google account in device Settings, or use Phone Number below."
        error is GetCredentialProviderConfigurationException ->
            "Google Play Services Credential Provider is unavailable or outdated on this device. Update Google Play Services or use Phone Number below."
        error is GetCredentialUnsupportedException ->
            "Google Credential Manager is unsupported on this device. Use Phone Number below."
        msg.contains("28444") ||
            msg.contains("DEVELOPER_ERROR", ignoreCase = true) ||
            msg.contains("10:", ignoreCase = true) ||
            msg.contains("reCAPTCHA", ignoreCase = true) ||
            msg.contains("APP_NOT_AUTHORIZED", ignoreCase = true) ->
            "Google Sign-In rejected this APK's signing fingerprint (SHA-1 mismatch). Rebuild using debug.keystore.base64 with matching app/google-services.json, or use Phone Number below."
        msg.contains("network", ignoreCase = true) ->
            "Network error while completing Google Sign-In. Check your internet connection and try again."
        else -> error.localizedMessage?.takeIf { it.isNotBlank() }
            ?: "Google Sign-In failed. Try again or use Phone Number below."
    }
}

private fun currentFirebaseUserOrNull(): FirebaseUser? = try {
    Firebase.auth.currentUser
} catch (_: IllegalStateException) {
    null
}

private suspend fun exchangeGoogleCredentialForFirebase(cred: Credential) {
    if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        withContext(NonCancellable) {
            Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        }
    } else {
        throw IllegalStateException("Unexpected credential type returned by Google Sign-In")
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope,
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    if (GoogleAuthCoordinator.interactiveSignInJob?.isActive == true) {
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    val effectiveScope = (context as? LifecycleOwner)?.lifecycleScope ?: scope
    GoogleAuthCoordinator.autoSignInJob?.cancel()
    GoogleAuthCoordinator.autoSignInJob = effectiveScope.launch {
        try {
            val activityCtx = (context as? Activity)?.let { MutableContextWrapper(it) } ?: context
            val cred = withTimeoutOrNull(4_000L) {
                credentialManager.getCredential(activityCtx, request).credential
            }
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                exchangeGoogleCredentialForFirebase(cred)
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
) {
    if (currentFirebaseUserOrNull() != null) {
        GoogleAuthCoordinator.markIdle()
        onAuthSuccess()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id).trim()
    } catch (_: Exception) {
        val msg = "Google Sign-In configuration missing: default_web_client_id not found"
        GoogleAuthCoordinator.markError(msg)
        onAuthError(msg)
        return
    }
    if (clientId.isEmpty()) {
        val msg = "Google Sign-In configuration is empty. Rebuild with app/google-services.json."
        GoogleAuthCoordinator.markError(msg)
        onAuthError(msg)
        return
    }
    val activity = context.findActivity()
    if (activity == null || activity.isFinishing || activity.isDestroyed) {
        val msg = "Unable to start Google Sign-In without an active Activity."
        GoogleAuthCoordinator.markError(msg)
        onAuthError(msg)
        return
    }

    GoogleAuthCoordinator.cancelAutoSignIn()
    GoogleAuthCoordinator.markLoading()

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val primaryRequest = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    val mutableContext = MutableContextWrapper(activity)

    GoogleAuthCoordinator.launchInteractive {
        try {
            val response = try {
                withTimeoutOrNull(GOOGLE_SIGN_IN_TIMEOUT_MS) {
                    credentialManager.getCredential(mutableContext, primaryRequest)
                } ?: throw IllegalStateException("Google Sign-In timed out waiting for account selection. Please try again.")
            } catch (primaryError: Exception) {
                if (primaryError is CancellationException) throw primaryError
                if (primaryError is GetCredentialCancellationException) throw primaryError

                val shouldFallbackToGoogleIdSheet =
                    primaryError is NoCredentialException ||
                        primaryError is GetCredentialInterruptedException ||
                        primaryError is GetCredentialUnknownException ||
                        primaryError is GetCredentialUnsupportedException
                if (!shouldFallbackToGoogleIdSheet) {
                    throw primaryError
                }

                Log.w(AUTH_TAG, "Primary Sign-In sheet unavailable (${primaryError.javaClass.simpleName}); retrying with single-option GoogleId sheet", primaryError)
                val fallbackOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(fallbackOption)
                    .build()
                withTimeoutOrNull(GOOGLE_SIGN_IN_TIMEOUT_MS) {
                    credentialManager.getCredential(mutableContext, fallbackRequest)
                } ?: throw IllegalStateException("Google Sign-In timed out waiting for account confirmation. Please try again.")
            }

            exchangeGoogleCredentialForFirebase(response.credential)
            GoogleAuthCoordinator.markIdle()
            onAuthSuccess()
        } catch (e: CancellationException) {
            if (currentFirebaseUserOrNull() != null) {
                GoogleAuthCoordinator.markIdle()
                onAuthSuccess()
                return@launchInteractive
            }
            Log.w(AUTH_TAG, "Google Sign-In coroutine cancelled before completion", e)
            val msg = "Google Sign-In was interrupted while switching screens. Please tap Sign in with Google again."
            GoogleAuthCoordinator.markError(msg)
            onAuthError(msg)
            throw e
        } catch (e: GetCredentialCancellationException) {
            if (currentFirebaseUserOrNull() != null) {
                GoogleAuthCoordinator.markIdle()
                onAuthSuccess()
                return@launchInteractive
            }
            Log.w(AUTH_TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            val cancelMsg = "Google Sign-In was cancelled or this APK's signing fingerprint isn't registered in Firebase. Make sure the APK was signed with debug.keystore.base64, or try again."
            GoogleAuthCoordinator.markError(cancelMsg)
            onAuthCancelled()
        } catch (e: GetCredentialException) {
            if (currentFirebaseUserOrNull() != null) {
                GoogleAuthCoordinator.markIdle()
                onAuthSuccess()
                return@launchInteractive
            }
            Log.e(AUTH_TAG, "Google CredentialManager failed: ${e.type} - ${e.message}", e)
            val friendly = mapGoogleSignInException(e)
            GoogleAuthCoordinator.markError(friendly)
            onAuthError(friendly)
        } catch (e: Exception) {
            if (currentFirebaseUserOrNull() != null) {
                GoogleAuthCoordinator.markIdle()
                onAuthSuccess()
                return@launchInteractive
            }
            Log.e(AUTH_TAG, "Google Sign-In failed", e)
            val friendly = mapGoogleSignInException(e)
            GoogleAuthCoordinator.markError(friendly)
            onAuthError(friendly)
        }
    }
}

fun signOutWithCredentialClear(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {},
) {
    GoogleAuthCoordinator.markIdle()
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(AUTH_TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

private enum class AuthLegalModal {
    PRIVACY,
    TERMS,
}

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    VmAuthTheme {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val scope = rememberCoroutineScope()
        val credentialManager = remember(context) { CredentialManager.create(context) }
        val coordinatorUiState by GoogleAuthCoordinator.uiState.collectAsStateWithLifecycle()

        var isGoogleLoading by remember { mutableStateOf(coordinatorUiState is GoogleSignInUiState.Loading) }
        var isPhoneExpanded by remember { mutableStateOf(false) }
        var selectedDialCode by remember { mutableStateOf("+256") }
        var phoneInput by remember { mutableStateOf("") }
        var optionalDisplayName by remember { mutableStateOf("") }
        var verificationId by remember { mutableStateOf<String?>(null) }
        var resendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
        var sentE164Number by remember { mutableStateOf<String?>(null) }
        var otpCode by remember { mutableStateOf("") }
        var isPhoneLoading by remember { mutableStateOf(false) }
        var resendCooldownSeconds by remember { mutableIntStateOf(0) }
        var errorMessage by remember { mutableStateOf<String?>(null) }
        var statusMessage by remember { mutableStateOf<String?>(null) }
        var legalModal by remember { mutableStateOf<AuthLegalModal?>(null) }

        LaunchedEffect(coordinatorUiState) {
            when (val state = coordinatorUiState) {
                GoogleSignInUiState.Idle -> isGoogleLoading = false
                GoogleSignInUiState.Loading -> isGoogleLoading = true
                is GoogleSignInUiState.Error -> {
                    isGoogleLoading = false
                    if (errorMessage.isNullOrBlank()) {
                        errorMessage = state.message
                    }
                }
            }
        }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    if (currentFirebaseUserOrNull() != null) {
                        GoogleAuthCoordinator.markIdle()
                        isGoogleLoading = false
                        onAuthSuccess()
                    } else if (GoogleAuthCoordinator.interactiveSignInJob?.isActive != true &&
                        coordinatorUiState is GoogleSignInUiState.Loading
                    ) {
                        GoogleAuthCoordinator.markIdle()
                        isGoogleLoading = false
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        val isBusy = isGoogleLoading || isPhoneLoading

        LaunchedEffect(resendCooldownSeconds) {
            if (resendCooldownSeconds > 0) {
                delay(1000L)
                resendCooldownSeconds -= 1
            }
        }

        fun triggerSendOtp(isResend: Boolean) {
            if (isBusy || resendCooldownSeconds > 0) return
            val normalized = normalizePhoneToE164(phoneInput, selectedDialCode)
            if (normalized == null) {
                errorMessage = "Enter a valid phone number (e.g. 0755711754 or +256755711754)."
                return
            }
            errorMessage = null
            statusMessage = null
            isPhoneLoading = true
            sentE164Number = normalized
            startPhoneNumberVerification(
                context = context,
                e164PhoneNumber = normalized,
                optionalDisplayName = optionalDisplayName,
                resendToken = if (isResend) resendToken else null,
                scope = scope,
                onCodeSent = { vId, token ->
                    isPhoneLoading = false
                    verificationId = vId
                    resendToken = token
                    resendCooldownSeconds = SMS_RESEND_COOLDOWN_SECONDS
                    statusMessage = "SMS verification code sent to $normalized."
                },
                onInstantSuccess = {
                    isPhoneLoading = false
                    onAuthSuccess()
                },
                onVerificationError = { msg, startCooldown ->
                    isPhoneLoading = false
                    errorMessage = msg
                    if (startCooldown && resendCooldownSeconds == 0) {
                        resendCooldownSeconds = SMS_RESEND_COOLDOWN_SECONDS
                    }
                },
            )
        }

        fun triggerVerifyOtp() {
            val activeVerificationId = verificationId ?: return
            val cleanOtp = otpCode.filter { it.isDigit() }
            if (cleanOtp.length < 6) {
                errorMessage = "Enter the 6-digit SMS code sent to ${sentE164Number ?: "your phone"}."
                return
            }
            errorMessage = null
            isPhoneLoading = true
            val credential = PhoneAuthProvider.getCredential(activeVerificationId, cleanOtp)
            val authScope = (context as? LifecycleOwner)?.lifecycleScope ?: scope
            completePhoneCredentialSignIn(
                context = context.applicationContext,
                credential = credential,
                optionalDisplayName = optionalDisplayName,
                scope = authScope,
                onSuccess = {
                    isPhoneLoading = false
                    onAuthSuccess()
                },
                onError = { msg ->
                    isPhoneLoading = false
                    errorMessage = msg
                },
            )
        }

        val cardContent: @Composable () -> Unit = {
            AuthSignInCard(
                isGoogleLoading = isGoogleLoading,
                isPhoneExpanded = isPhoneExpanded,
                selectedDialCode = selectedDialCode,
                phoneInput = phoneInput,
                optionalDisplayName = optionalDisplayName,
                verificationId = verificationId,
                sentE164Number = sentE164Number,
                otpCode = otpCode,
                isPhoneLoading = isPhoneLoading,
                isBusy = isBusy,
                resendCooldownSeconds = resendCooldownSeconds,
                errorMessage = errorMessage,
                statusMessage = statusMessage,
                onGoogleClick = {
                    errorMessage = null
                    statusMessage = null
                    isGoogleLoading = true
                    onGoogleSignInClicked(
                        context = context,
                        credentialManager = credentialManager,
                        onAuthSuccess = {
                            isGoogleLoading = false
                            onAuthSuccess()
                        },
                        onAuthError = { msg ->
                            isGoogleLoading = false
                            errorMessage = msg
                        },
                        scope = scope,
                        onAuthCancelled = {
                            isGoogleLoading = false
                            errorMessage = "Google Sign-In was cancelled or this APK's signing fingerprint isn't registered in Firebase. Make sure the APK was signed with debug.keystore.base64, or try again."
                        },
                    )
                },
                onTogglePhone = {
                    isPhoneExpanded = !isPhoneExpanded
                    errorMessage = null
                },
                onSelectDialCode = { selectedDialCode = it },
                onPhoneInputChange = {
                    phoneInput = it
                    errorMessage = null
                },
                onDisplayNameChange = { optionalDisplayName = it.take(80) },
                onOtpCodeChange = { next ->
                    otpCode = next.filter { it.isDigit() }.take(6)
                    errorMessage = null
                },
                onSendOtp = { triggerSendOtp(isResend = false) },
                onResendOtp = { triggerSendOtp(isResend = true) },
                onVerifyOtp = { triggerVerifyOtp() },
                onChangeNumber = {
                    verificationId = null
                    otpCode = ""
                    statusMessage = null
                    errorMessage = null
                },
                onOpenPrivacy = { legalModal = AuthLegalModal.PRIVACY },
                onOpenTerms = { legalModal = AuthLegalModal.TERMS },
            )
        }

        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.tertiary,
                            MaterialTheme.colorScheme.background,
                        )
                    )
                )
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.ime)),
        ) {
            val isWideLayout = maxWidth >= 720.dp

            if (isWideLayout) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 28.dp, vertical = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.1f)
                            .widthIn(max = 560.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        AuthHeroBrandHeader(showFullHeroCopy = true)
                        AuthFeatureGrid()
                        AuthSupportFooter()
                    }
                    Column(
                        modifier = Modifier
                            .weight(0.9f)
                            .widthIn(max = 440.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        cardContent()
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    AuthHeroBrandHeader(
                        showFullHeroCopy = false,
                        modifier = Modifier.widthIn(max = 480.dp),
                    )
                    cardContent()
                    AuthFeatureGrid(modifier = Modifier.widthIn(max = 480.dp))
                    AuthSupportFooter(modifier = Modifier.widthIn(max = 480.dp))
                }
            }
        }

        when (legalModal) {
            AuthLegalModal.PRIVACY -> AuthInfoDialog(
                title = stringResource(id = R.string.auth_privacy_policy),
                body = stringResource(id = R.string.auth_privacy_dialog_body),
                onDismiss = { legalModal = null },
            )
            AuthLegalModal.TERMS -> AuthInfoDialog(
                title = stringResource(id = R.string.auth_terms_of_service),
                body = stringResource(id = R.string.auth_terms_dialog_body),
                onDismiss = { legalModal = null },
            )
            null -> Unit
        }
    }
}

@Composable
private fun AuthSignInCard(
    isGoogleLoading: Boolean,
    isPhoneExpanded: Boolean,
    selectedDialCode: String,
    phoneInput: String,
    optionalDisplayName: String,
    verificationId: String?,
    sentE164Number: String?,
    otpCode: String,
    isPhoneLoading: Boolean,
    isBusy: Boolean,
    resendCooldownSeconds: Int,
    errorMessage: String?,
    statusMessage: String?,
    onGoogleClick: () -> Unit,
    onTogglePhone: () -> Unit,
    onSelectDialCode: (String) -> Unit,
    onPhoneInputChange: (String) -> Unit,
    onDisplayNameChange: (String) -> Unit,
    onOtpCodeChange: (String) -> Unit,
    onSendOtp: () -> Unit,
    onResendOtp: () -> Unit,
    onVerifyOtp: () -> Unit,
    onChangeNumber: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenTerms: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 440.dp)
            .testTag("auth_gate_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            VmAppIconBadge(size = 56.dp, cornerRadius = 16.dp)

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = stringResource(id = R.string.auth_welcome_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.ExtraBold,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(id = R.string.auth_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_error_banner"),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        if (isPhoneExpanded && errorMessage.contains("Google", ignoreCase = true) && !isBusy) {
                            TextButton(
                                onClick = onGoogleClick,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("phone_error_google_fallback_button"),
                            ) {
                                Text(stringResource(id = R.string.auth_google_button))
                            }
                        }
                    }
                }
            }

            if (statusMessage != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_status_banner"),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = onGoogleClick,
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                    disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("google_sign_in_button"),
            ) {
                GoogleGLogo(size = 18.dp)
                Spacer(modifier = Modifier.width(10.dp))
                if (isGoogleLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(id = R.string.auth_signing_in),
                        style = MaterialTheme.typography.labelLarge,
                    )
                } else {
                    Text(
                        text = stringResource(id = R.string.auth_google_button),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                )
                Text(
                    text = stringResource(id = R.string.auth_or_divider),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedButton(
                onClick = onTogglePhone,
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("phone_sign_in_toggle_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Phone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isPhoneExpanded) {
                        stringResource(id = R.string.auth_phone_hide)
                    } else {
                        stringResource(id = R.string.auth_phone_toggle)
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            AnimatedVisibility(visible = isPhoneExpanded) {
                PhoneAuthSection(
                    selectedDialCode = selectedDialCode,
                    onSelectDialCode = onSelectDialCode,
                    phoneInput = phoneInput,
                    onPhoneInputChange = onPhoneInputChange,
                    optionalDisplayName = optionalDisplayName,
                    onDisplayNameChange = onDisplayNameChange,
                    verificationId = verificationId,
                    sentE164Number = sentE164Number,
                    otpCode = otpCode,
                    onOtpCodeChange = onOtpCodeChange,
                    isPhoneLoading = isPhoneLoading,
                    isBusy = isBusy,
                    resendCooldownSeconds = resendCooldownSeconds,
                    onSendOtp = onSendOtp,
                    onResendOtp = onResendOtp,
                    onVerifyOtp = onVerifyOtp,
                    onChangeNumber = onChangeNumber,
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(id = R.string.auth_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            AuthLegalRow(
                onOpenPrivacy = onOpenPrivacy,
                onOpenTerms = onOpenTerms,
            )
        }
    }
}

@Composable
private fun PhoneAuthSection(
    selectedDialCode: String,
    onSelectDialCode: (String) -> Unit,
    phoneInput: String,
    onPhoneInputChange: (String) -> Unit,
    optionalDisplayName: String,
    onDisplayNameChange: (String) -> Unit,
    verificationId: String?,
    sentE164Number: String?,
    otpCode: String,
    onOtpCodeChange: (String) -> Unit,
    isPhoneLoading: Boolean,
    isBusy: Boolean,
    resendCooldownSeconds: Int,
    onSendOtp: () -> Unit,
    onResendOtp: () -> Unit,
    onVerifyOtp: () -> Unit,
    onChangeNumber: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (verificationId == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DIAL_CODE_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = selectedDialCode == preset.code,
                            onClick = { onSelectDialCode(preset.code) },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.heightIn(min = 36.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = onPhoneInputChange,
                    label = { Text(stringResource(id = R.string.auth_phone_number_label)) },
                    placeholder = { Text(stringResource(id = R.string.auth_phone_number_hint)) },
                    leadingIcon = {
                        Icon(imageVector = Icons.Filled.Phone, contentDescription = null)
                    },
                    singleLine = true,
                    enabled = !isBusy,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Next,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("phone_number_input"),
                )

                OutlinedTextField(
                    value = optionalDisplayName,
                    onValueChange = onDisplayNameChange,
                    label = { Text(stringResource(id = R.string.auth_phone_name_label)) },
                    placeholder = { Text(stringResource(id = R.string.auth_phone_name_hint)) },
                    leadingIcon = {
                        Icon(imageVector = Icons.Filled.Person, contentDescription = null)
                    },
                    singleLine = true,
                    enabled = !isBusy,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSendOtp() }),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("phone_display_name_input"),
                )

                Button(
                    onClick = onSendOtp,
                    enabled = !isBusy && resendCooldownSeconds == 0,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("send_sms_code_button"),
                ) {
                    if (isPhoneLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(stringResource(id = R.string.auth_sending_code))
                    } else if (resendCooldownSeconds > 0) {
                        Text(stringResource(id = R.string.auth_resend_cooldown, resendCooldownSeconds))
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Sms,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(id = R.string.auth_send_code))
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = sentE164Number.orEmpty(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(
                        onClick = onChangeNumber,
                        enabled = !isBusy,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("phone_change_number_button"),
                    ) {
                        Text(stringResource(id = R.string.auth_change_number))
                    }
                }

                OutlinedTextField(
                    value = otpCode,
                    onValueChange = onOtpCodeChange,
                    label = { Text(stringResource(id = R.string.auth_otp_label)) },
                    placeholder = { Text(stringResource(id = R.string.auth_otp_hint)) },
                    leadingIcon = {
                        Icon(imageVector = Icons.Filled.Sms, contentDescription = null)
                    },
                    singleLine = true,
                    enabled = !isBusy,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onVerifyOtp() }),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sms_otp_input"),
                )

                Button(
                    onClick = onVerifyOtp,
                    enabled = !isBusy && otpCode.length == 6,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("verify_sms_code_button"),
                ) {
                    if (isPhoneLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(stringResource(id = R.string.auth_verifying_code))
                    } else {
                        Text(stringResource(id = R.string.auth_verify_code))
                    }
                }

                OutlinedButton(
                    onClick = onResendOtp,
                    enabled = !isBusy && resendCooldownSeconds == 0,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("resend_sms_code_button"),
                ) {
                    Text(
                        text = if (resendCooldownSeconds > 0) {
                            stringResource(id = R.string.auth_resend_cooldown, resendCooldownSeconds)
                        } else {
                            stringResource(id = R.string.auth_resend_ready)
                        }
                    )
                }
            }

            Text(
                text = stringResource(id = R.string.auth_phone_cooldown_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
