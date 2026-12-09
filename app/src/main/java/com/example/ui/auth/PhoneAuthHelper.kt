package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.data.UserProfileRepository
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthMissingActivityForRecaptchaException
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

private const val PHONE_AUTH_TAG = "PhoneAuth"
private val E164_REGEX = Regex("^\\+[1-9][0-9]{7,14}$")

internal object PhoneAuthProfileState {
    @Volatile
    var pendingDisplayName: String = ""
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal data class DialCodePreset(
    val code: String,
    val label: String,
)

internal val DIAL_CODE_PRESETS = listOf(
    DialCodePreset("+256", "UG +256"),
    DialCodePreset("+254", "KE +254"),
    DialCodePreset("+255", "TZ +255"),
    DialCodePreset("+250", "RW +250"),
    DialCodePreset("+1", "US +1"),
    DialCodePreset("+44", "UK +44"),
)

internal fun normalizePhoneToE164(rawInput: String, defaultDialCode: String = "+256"): String? {
    val cleaned = rawInput.trim().replace(Regex("[\\s\\-().]"), "")
    if (cleaned.isEmpty()) return null

    val candidate = when {
        cleaned.startsWith("+") -> "+" + cleaned.drop(1).filter { it.isDigit() }
        cleaned.startsWith("00") -> "+" + cleaned.drop(2).filter { it.isDigit() }
        cleaned.startsWith("0") -> {
            val dialDigits = defaultDialCode.filter { it.isDigit() }
            val localDigits = cleaned.dropWhile { it == '0' }.filter { it.isDigit() }
            if (localDigits.isEmpty()) "" else "+$dialDigits$localDigits"
        }
        else -> {
            val dialDigits = defaultDialCode.filter { it.isDigit() }
            val digits = cleaned.filter { it.isDigit() }
            when {
                digits.isEmpty() -> ""
                dialDigits.isNotEmpty() && digits.startsWith(dialDigits) && digits.length >= dialDigits.length + 7 ->
                    "+$digits"
                else -> "+$dialDigits$digits"
            }
        }
    }

    return candidate.takeIf { E164_REGEX.matches(it) }
}

internal fun hasRecaptchaBrowserHandler(context: Context): Boolean {
    return try {
        val intent = Intent(Intent.ACTION_VIEW, "https://accounts.google.com".toUri()).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        intent.resolveActivity(context.packageManager) != null
    } catch (_: Exception) {
        false
    }
}

internal fun mapPhoneAuthError(exception: Exception): Pair<String, Boolean> {
    val msg = exception.message.orEmpty()
    val errorCode = (exception as? FirebaseAuthException)?.errorCode.orEmpty()
    val isQuotaOrRateLimit = exception is FirebaseTooManyRequestsException ||
        msg.contains("QUOTA_EXCEEDED", ignoreCase = true) ||
        msg.contains("TOO_MANY_ATTEMPTS", ignoreCase = true) ||
        msg.contains("quota", ignoreCase = true) ||
        msg.contains("blocked all requests", ignoreCase = true)

    if (isQuotaOrRateLimit) {
        return Pair(
            "SMS quota or rate limit reached for now. Please wait for the cooldown timer or tap Sign in with Google above.",
            true
        )
    }
    if (errorCode == "ERROR_OPERATION_NOT_ALLOWED" || msg.contains("OPERATION_NOT_ALLOWED", ignoreCase = true)) {
        return Pair(
            "Phone sign-in is disabled in Firebase Authentication for this project. Enable Phone under Sign-in method or use Sign in with Google.",
            false
        )
    }
    if (msg.contains("BILLING_NOT_ENABLED", ignoreCase = true) ||
        msg.contains("billing", ignoreCase = true) ||
        msg.contains("SMS_NOT_ALLOWED", ignoreCase = true) ||
        msg.contains("REGION_NOT_SUPPORTED", ignoreCase = true)
    ) {
        return Pair(
            "Firebase SMS sending requires Blaze billing or an enabled SMS region for this country. You can tap Sign in with Google above anytime.",
            false
        )
    }
    if (exception is FirebaseAuthInvalidCredentialsException) {
        return Pair(
            "Invalid phone number or 6-digit SMS code. Check your digits and try again.",
            false
        )
    }
    if (exception is FirebaseAuthMissingActivityForRecaptchaException ||
        msg.contains("Integrity API error", ignoreCase = true) ||
        msg.contains("CANNOT_BIND_TO_SERVICE", ignoreCase = true) ||
        msg.contains("Play Store", ignoreCase = true) ||
        msg.contains("Recaptcha Enterprise siteKey", ignoreCase = true) ||
        msg.contains("CAPTCHA_CHECK_FAILED", ignoreCase = true) ||
        msg.contains("MISSING_RECAPTCHA", ignoreCase = true) ||
        msg.contains("app verification", ignoreCase = true) ||
        msg.contains("MISSING_CLIENT_IDENTIFIER", ignoreCase = true) ||
        msg.contains("APP_NOT_AUTHORIZED", ignoreCase = true) ||
        msg.contains("INVALID_APP_CREDENTIAL", ignoreCase = true) ||
        msg.contains("reCAPTCHA", ignoreCase = true)
    ) {
        return Pair(
            "Phone verification could not complete because Google Play Integrity or reCAPTCHA verification is unavailable on this device/Play Store build. Update Play Store & Chrome, or tap Sign in with Google above.",
            false
        )
    }
    if (errorCode == "ERROR_INTERNAL_ERROR" || msg.contains("internal error", ignoreCase = true)) {
        return Pair(
            "Phone SMS verification hit an internal Play Integrity / reCAPTCHA error on this device. Please update Play Store or use Sign in with Google above.",
            false
        )
    }
    return Pair(
        exception.localizedMessage ?: "Phone sign-in failed. Please try again or use Sign in with Google.",
        false
    )
}

internal fun startPhoneNumberVerification(
    context: Context,
    e164PhoneNumber: String,
    optionalDisplayName: String,
    resendToken: PhoneAuthProvider.ForceResendingToken?,
    scope: CoroutineScope,
    onCodeSent: (verificationId: String, token: PhoneAuthProvider.ForceResendingToken) -> Unit,
    onInstantSuccess: () -> Unit,
    onVerificationError: (message: String, startCooldown: Boolean) -> Unit,
) {
    val activity = context.findActivity()
    if (activity == null || activity.isFinishing || activity.isDestroyed) {
        onVerificationError("Unable to verify phone number without an active screen.", false)
        return
    }

    val mainHandler = Handler(Looper.getMainLooper())
    PhoneAuthProfileState.pendingDisplayName = optionalDisplayName.trim().take(80)
    val effectiveScope = (activity as? LifecycleOwner)?.lifecycleScope ?: scope
    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            completePhoneCredentialSignIn(
                context = activity.applicationContext,
                credential = credential,
                optionalDisplayName = optionalDisplayName,
                scope = effectiveScope,
                onSuccess = { mainHandler.post(onInstantSuccess) },
                onError = { msg -> mainHandler.post { onVerificationError(msg, false) } },
            )
        }

        override fun onVerificationFailed(e: FirebaseException) {
            Log.w(PHONE_AUTH_TAG, "Phone verification failed: ${e.message}", e)
            val (friendlyMsg, startCooldown) = mapPhoneAuthError(e)
            mainHandler.post { onVerificationError(friendlyMsg, startCooldown) }
        }

        override fun onCodeSent(
            verificationId: String,
            token: PhoneAuthProvider.ForceResendingToken,
        ) {
            mainHandler.post { onCodeSent(verificationId, token) }
        }
    }

    try {
        try {
            Firebase.auth.useAppLanguage()
        } catch (_: Exception) {
        }
        val builder = PhoneAuthOptions.newBuilder(Firebase.auth)
            .setPhoneNumber(e164PhoneNumber)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)
        if (resendToken != null) {
            builder.setForceResendingToken(resendToken)
        }
        PhoneAuthProvider.verifyPhoneNumber(builder.build())
    } catch (e: Exception) {
        Log.e(PHONE_AUTH_TAG, "Failed to initiate phone verification", e)
        val (friendlyMsg, startCooldown) = mapPhoneAuthError(e)
        onVerificationError(friendlyMsg, startCooldown)
    }
}

internal fun completePhoneCredentialSignIn(
    context: Context? = null,
    credential: PhoneAuthCredential,
    optionalDisplayName: String,
    scope: CoroutineScope,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
) {
    val cleanName = optionalDisplayName.trim().take(80)
    PhoneAuthProfileState.pendingDisplayName = cleanName
    scope.launch {
        try {
            withContext(NonCancellable) {
                val result = Firebase.auth.signInWithCredential(credential).await()
                val signedInUser = result.user ?: Firebase.auth.currentUser
                if (cleanName.isNotEmpty() && signedInUser != null) {
                    try {
                        signedInUser.updateProfile(
                            userProfileChangeRequest { displayName = cleanName }
                        ).await()
                        signedInUser.reload().await()
                    } catch (profileErr: CancellationException) {
                        throw profileErr
                    } catch (profileErr: Exception) {
                        Log.w(PHONE_AUTH_TAG, "Display name update skipped: ${profileErr.message}")
                    }
                    if (context != null) {
                        try {
                            UserProfileRepository(context.applicationContext)
                                .syncSignedInUser(Firebase.auth.currentUser ?: signedInUser)
                        } catch (_: Exception) {
                        }
                    }
                }
            }
            onSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(PHONE_AUTH_TAG, "Phone credential sign-in failed", e)
            val (friendlyMsg, _) = mapPhoneAuthError(e)
            onError(friendlyMsg)
        }
    }
}
