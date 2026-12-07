package com.cy.codex.ui.markdown

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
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
    fun browsingAnEarlierPageWhileStreamingKeepsThePageUntilFollowingResumes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val paragraph = "界".repeat(2800)
        val first = List(8) { "段落 $it $paragraph" }.joinToString("\n\n")
        val appended = first + "\n\n" + first
        val firstCount = MarkdownParser.parse(first).pages.size
        val finalCount = MarkdownParser.parse(appended).pages.size
        var message by mutableStateOf(first)
        var following by mutableStateOf(true)
        host.setContent {
            CodexTheme(dynamicColor = false) {
                CodexMarkdown(
                    message,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    followTail = following,
                    onBrowsePage = { following = false },
                )
            }
        }

        fun awaitPage(
            current: Int,
            total: Int,
        ) {
            val label = context.getString(R.string.markdown_page, current, total)
            compose.waitUntil(timeoutMillis = 10_000) {
                compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
            }
        }
        awaitPage(firstCount, firstCount)
        compose.onAllNodesWithText(context.getString(R.string.markdown_previous_page))[0].performClick()
        awaitPage(firstCount - 1, firstCount)
        compose.runOnIdle { message = appended }
        awaitPage(firstCount - 1, finalCount)
        compose.runOnIdle { following = true }
        awaitPage(finalCount, finalCount)
        compose.runOnIdle { following = false }
        awaitPage(finalCount, finalCount)
    }
}
