package com.cy.codex

import android.hardware.biometrics.BiometricManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.remote.PinnedHostKeyRepository
import com.cy.codex.remote.SshProfile
import com.cy.codex.state.ConnectionStore
import com.cy.codex.state.hardwareAesKey
import com.jcraft.jsch.HostKeyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher

@RunWith(AndroidJUnit4::class)
class HostTrustTest {
    @Test
    fun productionAccountKeyRequiresAuthorizationForTheCipherOperation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        val manager = context.getSystemService(BiometricManager::class.java)
        assumeTrue(manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS)
        val alias = "codex.fixture.${UUID.randomUUID()}"
        try {
            val key = hardwareAesKey(context, alias, create = true, requireBiometric = true)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            assertThrows(GeneralSecurityException::class.java) { cipher.doFinal("fixture".encodeToByteArray()) }
        } finally {
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry(alias)
            }
        }
    }

    @Test
    fun trustFollowsAddressAcrossAccountsAndServerDeletion() =
        runBlocking<Unit> {
            val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            val session = (context.applicationContext as CodexApplication).session
            val store = ConnectionStore(context)
            val host = "${UUID.randomUUID()}.invalid"
            val first = SshProfile(host, 2222, "alice")
            val key = "first public host key".encodeToByteArray()
            val initial = PinnedHostKeyRepository(first)
            assertEquals(HostKeyRepository.NOT_INCLUDED, initial.check(host, key))
            store.trustHost(first, requireNotNull(initial.rejection).fingerprint)
            val accountLabel = "test-$host"
            val accountId =
                withContext(Dispatchers.Main) {
                    session.createSshAccount(accountLabel, first.username, "fixture", null, "")
                    session.state.value.sshAccounts
                        .single { it.label == accountLabel }
                        .id
                }
            withContext(Dispatchers.Main) {
                session.saveServer(null, host, first.copy(username = ""), "", null, "", accountId)
            }
            val server =
                withTimeout(5000) {
                    session.state
                        .first { it.servers.any { s -> s.accountId == accountId } }
                        .servers
                        .single { it.accountId == accountId }
                }
            withContext(Dispatchers.Main) {
                val details = session.viewSshAccount(accountId)
                assertEquals(first.username, details.username)
                assertEquals(store.knownHost(first), details.hosts.single().second)
                session.removeServer(server.id)
                assertTrue(
                    session.state.value.sshAccounts
                        .any { it.id == accountId },
                )
                session.removeSshAccount(accountId)
            }

            val reloaded = ConnectionStore(context)
            val second = first.copy(host = host.uppercase() + ".", username = "bob")
            val known = PinnedHostKeyRepository(second.copy(fingerprint = reloaded.knownHost(second)))
            assertEquals(HostKeyRepository.OK, known.check(host, key))
            assertEquals(HostKeyRepository.CHANGED, known.check(host, "replacement".encodeToByteArray()))
            assertTrue(requireNotNull(known.rejection).changed)
            assertEquals("", reloaded.knownHost(second.copy(port = 22)))
        }
}
