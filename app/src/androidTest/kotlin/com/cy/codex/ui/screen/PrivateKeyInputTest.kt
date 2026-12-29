package com.cy.codex.ui.screen

import android.content.ClipData
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.CodexApplication
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.ui.ForegroundComposeHost
import com.cy.codex.ui.theme.CodexTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.yukonga.miuix.kmp.basic.Scaffold
import java.io.File

@OptIn(ExperimentalTestApi::class)
class PrivateKeyInputTest {
    @get:Rule val compose = createEmptyComposeRule()

    @get:Rule val host = ForegroundComposeHost()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as CodexApplication

    private val clipboard =
        object : Clipboard {
            var reads = 0
            var text: String? = null

            override suspend fun getClipEntry(): ClipEntry? {
                reads++
                return text?.let { ClipEntry(ClipData.newPlainText("", it)) }
            }

            override suspend fun setClipEntry(clipEntry: ClipEntry?) = error("Unexpected write")

            @Suppress("OVERRIDE_DEPRECATION")
            override val nativeClipboard: android.content.ClipboardManager get() = error("Unexpected native access")
        }

    private fun text(id: Int) = compose.onNodeWithText(app.getString(id))

    @Test
    fun pasteOnlyOnRequestAndDiscardSecretsWhenLeaving() {
        val state = PrivateKeyInputState()
        var visible by mutableStateOf(true)
        host.setContent {
            CodexTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalClipboard provides clipboard) {
                    Column { if (visible) PrivateKeyInput(state, enabled = true) }
                }
            }
        }
        val paste = text(R.string.connection_key_paste)
        paste.assertIsDisplayed()
        assertEquals(0, clipboard.reads)
        paste.performClick()
        text(R.string.connection_clipboard_empty).assertDoesNotExist()
        clipboard.text = "ssh-ed25519 public-fixture"
        paste.performClick()
        text(R.string.connection_clipboard_invalid).assertDoesNotExist()
        clipboard.text = "x".repeat(128 * 1024 + 1)
        paste.performClick()
        text(R.string.connection_key_too_large).assertDoesNotExist()
        assertFalse(state.hasKey)
        clipboard.text = fixture.replace("\n", "\r\n").trim()
        paste.performClick()
        text(R.string.connection_key_pasted).assertIsDisplayed()
        compose.onNodeWithText("fixture-body", substring = true, useUnmergedTree = true).assertDoesNotExist()
        assertEquals(fixture, state.copyKey()?.decodeToString())
        compose.onNode(hasSetTextAction()).performTextInput("example")
        paste.performClick()
        compose.runOnIdle { assertTrue(state.passphrase.text.isEmpty()) }
        compose.onNodeWithContentDescription(app.getString(R.string.connection_key_clear)).performClick()
        text(R.string.connection_key_pasted).assertDoesNotExist()
        val file = fixture.encodeToByteArray()
        compose.runOnIdle { state.select(file, "fixture.txt") }
        compose.onNodeWithText("fixture.txt").assertIsDisplayed()
        compose.runOnIdle { visible = false }
        compose.runOnIdle {
            assertTrue(file.all { it == 0.toByte() })
            assertFalse(state.hasKey)
            assertEquals(5, clipboard.reads)
        }
    }

    @Test
    fun incompleteClipboardTextDoesNotReplaceAKeyWithInvalidData() {
        val state = PrivateKeyInputState()
        state.paste(fixture)
        assertTrue(state.hasKey)
        for (invalid in listOf(fixture.replace("fixture-body", " "), fixture.substringBefore("-----END"), "PuTTY-User-Key-File-3:")) {
            state.paste(invalid)
            assertFalse(state.hasKey)
            assertEquals(R.string.connection_clipboard_invalid, state.error)
        }
    }

    @Test
    fun addAccountWithPastedKey() {
        var saved = false
        val actions =
            object : ClientActions by app.session {
                override suspend fun createSshAccount(
                    label: String,
                    username: String,
                    password: String,
                    privateKey: ByteArray?,
                    passphrase: String,
                ) {
                    assertEquals("工作站", label)
                    assertEquals("developer", username)
                    assertEquals("", password)
                    assertEquals(fixture, privateKey?.decodeToString())
                    assertEquals("sample", passphrase)
                    saved = true
                }
            }
        clipboard.text = fixture
        host.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(412.dp, 880.dp))) {
                CodexTheme(darkTheme = false, dynamicColor = false) {
                    CompositionLocalProvider(LocalClipboard provides clipboard) {
                        Scaffold(modifier = Modifier.fillMaxSize().testTag("account")) {
                            ConnectionScreen(
                                state = ClientState(),
                                actions = actions,
                                pageInsets = WindowInsets(0),
                            )
                        }
                    }
                }
            }
        }
        text(R.string.ssh_add_account).performScrollTo().performClick()
        text(R.string.server_auth_method).performScrollTo().performClick()
        text(R.string.server_auth_key).performClick()
        text(R.string.connection_key).assertIsDisplayed()
        assertEquals(0, clipboard.reads)
        text(R.string.connection_key_paste).performClick()
        text(R.string.connection_key_pasted).assertIsDisplayed()
        val capture = compose.onNodeWithTag("account").captureToImage().asAndroidBitmap()
        File(app.cacheDir, "private-key.png").outputStream().use { capture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("工作站")
        fields[1].performTextInput("developer")
        fields[2].performTextInput("sample")
        text(R.string.server_save).performScrollTo().performClick()
        compose.runOnIdle { assertTrue(saved) }
    }

    private val fixture = "-----BEGIN OPENSSH PRIVATE KEY-----\nfixture-body\n-----END OPENSSH PRIVATE KEY-----\n"
}
