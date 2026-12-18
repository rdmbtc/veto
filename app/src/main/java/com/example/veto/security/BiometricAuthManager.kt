package com.example.veto.security

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

enum class BiometricCapability(val label: String) {
    AVAILABLE("Hardware Biometrics Ready"),
    NOT_ENROLLED("Biometrics Not Enrolled"),
    UNAVAILABLE("Biometrics Unavailable"),
}

sealed interface BiometricAuthResult {
    data object Success : BiometricAuthResult
    data object Cancelled : BiometricAuthResult
    data class Unavailable(val reason: String) : BiometricAuthResult
    data class Error(val code: Int, val message: String) : BiometricAuthResult
}

interface BiometricAuthenticator {
    fun checkCapability(): BiometricCapability

    suspend fun authenticate(
        title: String,
        subtitle: String,
        description: String = "",
    ): BiometricAuthResult
}

/**
 * Hardware Android system `BiometricPrompt` authenticator backed by `androidx.biometric`.
 * Handles Android 11+ (`BIOMETRIC_STRONG or DEVICE_CREDENTIAL`) and API 24–29 safely.
 */
class SystemBiometricAuthenticator(
    private val activity: FragmentActivity,
) : BiometricAuthenticator {

    override fun checkCapability(): BiometricCapability = checkDeviceCapability(activity)

    override suspend fun authenticate(
        title: String,
        subtitle: String,
        description: String,
    ): BiometricAuthResult {
        val capability = checkCapability()
        if (capability != BiometricCapability.AVAILABLE) {
            return BiometricAuthResult.Unavailable(
                reason = if (capability == BiometricCapability.NOT_ENROLLED) {
                    "No fingerprint, face, or screen lock enrolled on this device"
                } else {
                    "Hardware biometric authentication is unavailable on this device"
                },
            )
        }

        val executor = ContextCompat.getMainExecutor(activity)
        return suspendCancellableCoroutine { cont ->
            executor.execute {
                if (activity.isFinishing || activity.isDestroyed) {
                    if (cont.isActive) cont.resume(BiometricAuthResult.Cancelled)
                    return@execute
                }

                val callback = object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (cont.isActive) cont.resume(BiometricAuthResult.Success)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (!cont.isActive) return
                        when (errorCode) {
                            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                            BiometricPrompt.ERROR_USER_CANCELED,
                            BiometricPrompt.ERROR_CANCELED,
                            -> cont.resume(BiometricAuthResult.Cancelled)

                            BiometricPrompt.ERROR_NO_BIOMETRICS,
                            BiometricPrompt.ERROR_HW_NOT_PRESENT,
                            BiometricPrompt.ERROR_HW_UNAVAILABLE,
                            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
                            -> cont.resume(BiometricAuthResult.Unavailable(errString.toString()))

                            else -> cont.resume(BiometricAuthResult.Error(errorCode, errString.toString()))
                        }
                    }

                    override fun onAuthenticationFailed() {
                        // System BiometricPrompt keeps the sheet open and lets the user retry
                    }
                }

                val prompt = BiometricPrompt(activity, executor, callback)
                val promptInfo = buildPromptInfo(title, subtitle, description)
                cont.invokeOnCancellation {
                    runCatching { prompt.cancelAuthentication() }
                }
                runCatching {
                    prompt.authenticate(promptInfo)
                }.onFailure { err ->
                    if (cont.isActive) {
                        cont.resume(BiometricAuthResult.Error(-1, err.message ?: "Unable to launch BiometricPrompt"))
                    }
                }
            }
        }
    }

    private fun buildPromptInfo(
        title: String,
        subtitle: String,
        description: String,
    ): BiometricPrompt.PromptInfo {
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setConfirmationRequired(true)

        if (description.isNotBlank()) {
            builder.setDescription(description)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // BIOMETRIC_WEAK | DEVICE_CREDENTIAL accepts both Class 3 Fingerprint AND Class 2 Face Unlock
            // on Android 11–16 devices (e.g. POCO / Xiaomi / Samsung), plus screen-lock fallback.
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        } else {
            // On API 24–29 combining BIOMETRIC | DEVICE_CREDENTIAL throws IllegalArgumentException.
            // Use BIOMETRIC_WEAK with an explicit negative button for reliable cross-API support.
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            builder.setNegativeButtonText("Cancel")
        }
        return builder.build()
    }

    companion object {
        fun checkDeviceCapability(context: Context): BiometricCapability {
            val manager = BiometricManager.from(context)
            val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            } else {
                BiometricManager.Authenticators.BIOMETRIC_WEAK
            }
            return when (manager.canAuthenticate(authenticators)) {
                BiometricManager.BIOMETRIC_SUCCESS -> BiometricCapability.AVAILABLE
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricCapability.NOT_ENROLLED
                else -> BiometricCapability.UNAVAILABLE
            }
        }
    }
}
