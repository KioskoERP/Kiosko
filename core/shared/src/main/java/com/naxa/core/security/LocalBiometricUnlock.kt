package com.naxa.core.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.naxa.core.R
import java.util.concurrent.Executor

/** Optional fingerprint/strong-biometric unlock. The local PIN remains the fallback. */
object LocalBiometricUnlock {
    fun isAvailable(activity: FragmentActivity): Boolean =
        BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

    fun authenticate(
        activity: FragmentActivity,
        onAuthenticated: () -> Unit,
        onFallbackRequired: () -> Unit,
    ) {
        if (!isAvailable(activity)) {
            onFallbackRequired()
            return
        }
        val executor: Executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onAuthenticated()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onFallbackRequired()
                }

                override fun onAuthenticationFailed() {
                    // The system prompt remains visible for another biometric attempt.
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.local_unlock_pin_title))
            .setSubtitle(activity.getString(R.string.local_unlock_pin_hint))
            .setNegativeButtonText(activity.getString(R.string.local_unlock_use_pin))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        prompt.authenticate(info)
    }
}
