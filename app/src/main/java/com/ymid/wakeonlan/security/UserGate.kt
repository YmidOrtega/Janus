package com.ymid.wakeonlan.security

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.ymid.wakeonlan.R
import java.security.Signature

/** The one place that asks for a fingerprint or PIN. */
object UserGate {

    private const val AUTHENTICATORS = BIOMETRIC_STRONG or DEVICE_CREDENTIAL

    fun interface OnGranted {
        /** [signature] is the one passed to [ask], now unlocked by the Keystore for a single use. */
        fun onGranted(signature: Signature?)
    }

    @JvmStatic
    fun hasScreenLock(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    @JvmStatic
    fun canAsk(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            hasScreenLock(context)
        }

    @JvmStatic
    fun ask(activity: FragmentActivity, subtitle: String, signature: Signature?, onGranted: OnGranted, onDenied: Runnable) {
        if (!canAsk(activity)) {
            Toast.makeText(activity, R.string.auth_device_action_unavailable, Toast.LENGTH_LONG).show()
            onDenied.run()
            return
        }

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) =
                onGranted.onGranted(result.cryptoObject?.signature ?: signature)

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                Toast.makeText(activity, R.string.auth_device_action_failed, Toast.LENGTH_SHORT).show()
                onDenied.run()
            }
        }

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.auth_device_action_title))
            .setSubtitle(subtitle)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setAllowedAuthenticators(AUTHENTICATORS)
                } else {
                    @Suppress("DEPRECATION")
                    setDeviceCredentialAllowed(true)
                }
            }
            .build()

        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
        if (signature != null) {
            prompt.authenticate(info, BiometricPrompt.CryptoObject(signature))
        } else {
            prompt.authenticate(info)
        }
    }
}
