package com.cy.codex.ui.markdown

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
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
    fun longReplyAndStreamingAppendShareOneScroll() {
        val first = "Start"
        val last = "End of original reply"
        val appended = "Streamed addition"
        var message by mutableStateOf(
            (listOf(first) + List(80) { "Paragraph $it " + "sample ".repeat(40) } + last).joinToString("\n\n"),
        )
        host.setContent {
            CodexTheme(dynamicColor = false) {
                CodexMarkdown(message, modifier = Modifier.verticalScroll(rememberScrollState()))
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
        compose.onNodeWithText(appended).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(first).performScrollTo().assertIsDisplayed()
    }
}
