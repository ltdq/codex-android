package com.cy.codex.state

import android.app.Activity
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import com.cy.codex.R
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.crypto.Cipher
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class AccountAuthentication {
    private var activity: Activity? = null
    private var signal: CancellationSignal? = null

    fun attach(host: Activity) {
        activity = host
    }

    fun detach(host: Activity) {
        if (activity === host) {
            activity = null
            signal?.cancel()
        }
    }

    suspend fun authorize(
        cipher: Cipher,
        label: String,
    ): Cipher {
        val host = activity ?: error("请打开应用以验证 SSH 账户")
        check(signal == null) { "请先完成当前的生物验证" }
        val cancellation = CancellationSignal()
        signal = cancellation
        try {
            return suspendCancellableCoroutine { result ->
                result.invokeOnCancellation { cancellation.cancel() }
                val prompt =
                    BiometricPrompt
                        .Builder(host)
                        .setTitle(host.getString(R.string.ssh_authenticate))
                        .setSubtitle(label)
                        .setAllowedAuthenticators(BIOMETRIC_STRONG)
                        .setNegativeButton(host.getString(R.string.cancel), host.mainExecutor) { _, _ ->
                            if (result.isActive) {
                                result.resumeWithException(
                                    IllegalStateException(host.getString(R.string.ssh_auth_cancelled)),
                                )
                            }
                        }.build()
                prompt.authenticate(
                    BiometricPrompt.CryptoObject(cipher),
                    cancellation,
                    host.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(authentication: BiometricPrompt.AuthenticationResult) {
                            if (result.isActive) result.resume(requireNotNull(authentication.cryptoObject?.cipher))
                        }

                        override fun onAuthenticationError(
                            code: Int,
                            message: CharSequence,
                        ) {
                            if (result.isActive) result.resumeWithException(IllegalStateException(message.toString()))
                        }
                    },
                )
            }
        } finally {
            signal = null
        }
    }
}
