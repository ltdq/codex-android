package com.cy.codex.state

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import com.cy.codex.R
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory

internal fun hardwareAesKey(
    context: Context,
    alias: String,
    create: Boolean,
    requireBiometric: Boolean,
): SecretKey {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val key =
        store.getKey(alias, null) as? SecretKey ?: run {
            check(create) { context.getString(R.string.ssh_key_unavailable) }
            if (requireBiometric) {
                val status =
                    context
                        .getSystemService(
                            BiometricManager::class.java,
                        ).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                check(status == BiometricManager.BIOMETRIC_SUCCESS) { context.getString(R.string.ssh_biometric_needed) }
            }
            val spec =
                KeyGenParameterSpec
                    .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            if (requireBiometric) {
                spec
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            }
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec.build()) }.generateKey()
        }
    val info = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore").getKeySpec(key, KeyInfo::class.java) as KeyInfo
    check(
        info.securityLevel in setOf(KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT, KeyProperties.SECURITY_LEVEL_STRONGBOX) &&
            (!requireBiometric || info.isUserAuthenticationRequirementEnforcedBySecureHardware),
    ) { context.getString(R.string.ssh_hardware_required) }
    return key
}
