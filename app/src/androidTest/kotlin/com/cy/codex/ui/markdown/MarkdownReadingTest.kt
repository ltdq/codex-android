package com.cy.codex.ui.markdown

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.R
import com.cy.codex.ui.ForegroundComposeHost
import com.cy.codex.ui.theme.CodexTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownReadingTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @get:Rule
    val host = ForegroundComposeHost()

    @Test
    fun inlineAndDisplayMathRenderAlongsideCopyableCode() {
        val copy = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.markdown_copy)
        val message = "行内公式 \$x + 7\$\n\n\$\$\n\\frac{2}{9}\n\$\$\n\n```kotlin\nval answer = 42\n```"
        host.setContent {
            CodexTheme(dynamicColor = false) {
                CodexMarkdown(message, modifier = Modifier.verticalScroll(rememberScrollState()))
            }
        }
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(copy).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("7", substring = true, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("9", substring = true, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(copy).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun openCodeFenceRefreshesBeforeClosingAndCanBeReplaced() {
        var source by mutableStateOf("Start\n\n```kotlin\nval first = 1\n")
        var active by mutableStateOf(true)
        host.setContent {
            CodexTheme(dynamicColor = false) { CodexMarkdown(text = source, streaming = active) }
        }

        fun awaitText(text: String) {
            compose.waitUntil(timeoutMillis = 10_000) {
                compose.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
        }

        awaitText("first")
        compose.runOnIdle { source += "val second = 2\n" }
        awaitText("second")
        compose.runOnIdle { source += "```\n\nFinished" }
        awaitText("Finished")
        compose.runOnIdle { source = "Replacement" }
        awaitText("Replacement")
        compose.runOnIdle { active = false }
        compose.onNodeWithText("Replacement").assertIsDisplayed()
        compose.onNodeWithText("Start").assertDoesNotExist()
    }

    @Test
    fun longReplyAndStreamingAppendShareOneScroll() {
        val first = "Start"
        val last = "End of original reply"
        val appended = "Streamed addition"
        var active by mutableStateOf(true)
        var message by mutableStateOf(
            (listOf(first) + List(80) { "Paragraph $it " + "sample ".repeat(40) } + last).joinToString("\n\n"),
        )
        host.setContent {
            CodexTheme(dynamicColor = false) {
                CodexMarkdown(message, modifier = Modifier.verticalScroll(rememberScrollState()), streaming = active)
            }
        }

        fun awaitText(text: String) {
            compose.waitUntil(timeoutMillis = 10_000) {
                compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        }

        awaitText(last)
        compose.onNodeWithText(first).assertIsDisplayed()
        compose.onNodeWithText(last).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { message += "\n\n$appended" }
        awaitText(appended)
        compose.runOnIdle { active = false }
        compose.onNodeWithText(appended).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(first).performScrollTo().assertIsDisplayed()
    }
}
