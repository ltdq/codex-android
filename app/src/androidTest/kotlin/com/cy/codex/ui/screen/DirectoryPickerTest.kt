package com.cy.codex.ui.screen

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.CodexApplication
import com.cy.codex.R
import com.cy.codex.remote.SshProfile
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.RemoteDirectory
import com.cy.codex.state.RemoteServer
import com.cy.codex.ui.ForegroundComposeHost
import com.cy.codex.ui.theme.CodexTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import java.io.IOException

@OptIn(ExperimentalTestApi::class)
class DirectoryPickerTest {
    @get:Rule val compose = createEmptyComposeRule()

    @get:Rule val host = ForegroundComposeHost()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as CodexApplication
    private val servers = listOf("Studio", "Build").map { RemoteServer(it, it, SshProfile(it, username = "")) }
    private var state by mutableStateOf(
        ClientState(servers = servers, activeServerId = "Studio", connection = ConnectionStatus.CONNECTED),
    )
    private val requests = mutableListOf<Pair<String, String?>>()
    private var project: Pair<String, String>? = null

    private fun mount(read: (String, String?) -> RemoteDirectory) {
        val actions =
            object : ClientActions by app.session {
                override fun connectServer(id: String) {
                    state = state.copy(backgroundConnections = mapOf(id to ConnectionStatus.CONNECTED))
                }

                override suspend fun readDirectory(
                    serverId: String,
                    path: String?,
                ): RemoteDirectory {
                    requests += serverId to path
                    return read(serverId, path)
                }

                override fun createProject(
                    serverId: String,
                    name: String,
                    cwd: String,
                    startThread: Boolean,
                ) {
                    project = serverId to cwd
                }
            }
        host.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(368.dp, 720.dp))) {
                CodexTheme(dynamicColor = false) {
                    Scaffold {
                        ProjectSessionDialog(
                            state = state,
                            actions = actions,
                            onDismiss = {},
                            onCreated = {},
                            onAddServer = {},
                            visible = true,
                            createProjectOnly = true,
                            backdrop = rememberLayerBackdrop(),
                        )
                    }
                }
            }
        }
    }

    private fun action(id: Int) = compose.onNode(hasClickAction() and hasText(app.getString(id)))

    private fun browse() = compose.onNodeWithTag("directory-browse").performScrollTo().performClick()

    @Test
    fun breadcrumbsAndHiddenFoldersUseAbsolutePathsOnTheSelectedServer() {
        mount { server, path ->
            val home = if (server == "Studio") "/home/amy" else "/home/ben"
            val folder = path ?: home
            RemoteDirectory(folder, if (folder == home) listOf(".work", "My Files") else emptyList())
        }
        browse()
        val hidden = compose.onNodeWithTag("folder/.work")
        hidden.assertDoesNotExist()
        action(R.string.workspace_show_hidden).performClick()
        hidden.assertIsDisplayed().performClick()
        compose.onNodeWithText(app.getString(R.string.workspace_no_folders)).assertIsDisplayed()
        compose.onNodeWithText("amy").performClick()
        compose.onNodeWithTag("folder/My Files").performClick()
        action(R.string.workspace_choose_folder).performClick()
        compose.onNodeWithText("/home/amy/My Files").assertIsDisplayed()

        compose.onNodeWithText("Build").performScrollTo().performClick()
        compose.onNodeWithText("/home/amy/My Files").assertDoesNotExist()
        browse()
        compose.onNodeWithText("ben").assertIsDisplayed()
        action(R.string.workspace_choose_folder).performClick()
        action(R.string.workspace_add).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(
                listOf(
                    "Studio" to null,
                    "Studio" to "/home/amy/.work",
                    "Studio" to "/home/amy",
                    "Studio" to "/home/amy/My Files",
                    "Build" to null,
                ),
                requests,
            )
            assertEquals("Build" to "/home/ben", project)
        }
    }

    @Test
    fun inaccessibleChildKeepsTheCurrentDirectoryAndRefreshTarget() {
        mount { _, path ->
            if (path == "/home/amy/private") throw IOException("Permission denied")
            RemoteDirectory("/home/amy", listOf("private"))
        }
        browse()
        compose.onNodeWithTag("folder/private").performClick()
        compose.onNodeWithText("amy").assertIsDisplayed()
        compose.onNodeWithContentDescription(app.getString(R.string.workspace_directory_retry)).performClick()
        action(R.string.workspace_choose_folder).performClick()
        compose.onNodeWithText("/home/amy").assertIsDisplayed()
        assertEquals(listOf(null, "/home/amy/private", "/home/amy"), requests.map { it.second })
    }

    @Test
    fun failedReadAllowsRetryAndManualEntryWithoutLosingTheTypedPath() {
        mount { _, path ->
            if (requests.size == 1) throw IOException("Permission denied")
            RemoteDirectory(requireNotNull(path), listOf("src"))
        }
        compose.onNode(hasSetTextAction() and hasText(app.getString(R.string.project_directory))).performTextReplacement("/work")
        browse()
        action(R.string.workspace_choose_folder).assertIsNotEnabled()
        compose.onNodeWithText(app.getString(R.string.workspace_directory_error)).assertDoesNotExist()
        action(R.string.workspace_directory_retry).performClick()
        compose.onNodeWithTag("folder/src").assertIsDisplayed().performClick()
        action(R.string.workspace_manual_path).performClick()
        compose.onNodeWithText("/work").assertIsDisplayed()
        action(R.string.workspace_add).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf("/work", "/work", "/work/src"), requests.map { it.second })
            assertEquals("Studio" to "/work", project)
        }
    }
}
