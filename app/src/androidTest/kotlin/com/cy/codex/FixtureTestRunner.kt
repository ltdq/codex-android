package com.cy.codex

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.runner.AndroidJUnitRunner
import com.cy.codex.remote.SshCredentials
import com.cy.codex.state.AccountVault
import com.cy.codex.state.SshAccount
import com.cy.codex.state.SshIdentity

class FixtureTestRunner : AndroidJUnitRunner() {
    override fun newApplication(
        cl: ClassLoader,
        className: String,
        context: Context,
    ): Application = super.newApplication(cl, FixtureApplication::class.java.name, context)
}

class FixtureApplication : CodexApplication() {
    // Instrumentation exercises real SSH without enrolling a biometric or opening the user's vault.
    override val sshAccountVault: AccountVault =
        object : AccountVault {
            private val identities = mutableMapOf<String, SshIdentity>()

            override suspend fun seal(
                account: SshAccount,
                identity: () -> SshIdentity,
            ): SshIdentity = identity().also { identities[account.id] = it.copyForConnection() }

            override suspend fun unlock(
                account: SshAccount,
                legacy: () -> SshIdentity,
            ) = identities.getValue(account.id).copyForConnection()

            override fun remove(id: String) {
                identities
                    .remove(id)
                    ?.credentials
                    ?.privateKey
                    ?.fill(0)
            }

            private fun SshIdentity.copyForConnection() =
                SshIdentity(username, SshCredentials(credentials.password, credentials.privateKey?.copyOf(), credentials.passphrase))
        }

    override fun getSharedPreferences(
        name: String,
        mode: Int,
    ): SharedPreferences = super.getSharedPreferences(if (name == "connection") "fixture-connections" else name, mode)

    override fun onCreate() {
        getSharedPreferences("connection", MODE_PRIVATE).edit().clear().apply()
        super.onCreate()
    }
}
