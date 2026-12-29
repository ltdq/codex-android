package com.cy.codex.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.CodexApplication
import com.cy.codex.R
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ModelOption
import com.cy.codex.state.PlanStep
import com.cy.codex.state.ThreadGoal
import com.cy.codex.state.TurnPlan
import com.cy.codex.ui.ForegroundComposeHost
import com.cy.codex.ui.styles.NavigationOverlayHost
import com.cy.codex.ui.theme.CodexTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

@RunWith(AndroidJUnit4::class)
class GlassMenuBackdropTest {
    @get:Rule val compose = createEmptyComposeRule()

    @get:Rule val host = ForegroundComposeHost()

    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as CodexApplication

    @Test
    fun modelAndEffortMenusSampleTheBackdropAndTheLowerMenu() {
        var scene by mutableStateOf(Color.White)
        var swatch by mutableStateOf("🟥")
        val first = ModelOption("first", "Model A", listOf("low", "medium", "high", "max"), isDefault = true)
        host.setContent {
            CodexTheme(dynamicColor = false) {
                val source = rememberLayerBackdrop(backgroundColor = Color.White)
                val menu = remember { ModelMenuState() }
                val models = listOf(first) + List(4) { ModelOption("other-$it", swatch.repeat(7)) }
                val state = ClientState(connection = ConnectionStatus.CONNECTED, models = models)
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.matchParentSize().layerBackdrop(source).background(scene))
                    // Only a menu sampling the recorded backdrop can see through this opaque cover.
                    Box(Modifier.matchParentSize().background(Color.Gray))
                    ModelPicker(state, menu, compact = true, modifier = Modifier.align(Alignment.BottomCenter))
                    ModelMenuPopup(state, app.session, menu, source)
                }
            }
        }

        compose.onNodeWithContentDescription(app.getString(R.string.conversation_model_settings)).performClick()
        val whitePrimary = menuColor("model-menu")
        compose.runOnIdle { scene = Color.Black }
        val blackPrimary = menuColor("model-menu")
        assertTrue("Primary menu ignored the scene: $whitePrimary -> $blackPrimary", whitePrimary.red - blackPrimary.red > .025f)

        compose.onNode(hasAnyAncestor(hasTestTag("model-menu")) and hasText(first.label)).performClick()
        val blackSecondary = menuColor("effort-menu")
        compose.runOnIdle { scene = Color.White }
        val whiteSecondary = menuColor("effort-menu")
        assertTrue("Effort menu ignored the scene: $blackSecondary -> $whiteSecondary", whiteSecondary.red - blackSecondary.red > .01f)

        compose.runOnIdle { swatch = "🟦" }
        val blueSecondary = menuColor("effort-menu")
        val shift = whiteSecondary.red - blueSecondary.red + blueSecondary.blue - whiteSecondary.blue
        assertTrue("Effort menu ignored the primary rows: $whiteSecondary -> $blueSecondary", shift > .004f)
    }

    @Test
    fun progressStripsSampleTheTimelineBehindTheFooter() {
        var surface by mutableStateOf(Color.White)
        host.setContent {
            CodexTheme(dynamicColor = false) {
                ConversationFrame(
                    footerVisibility = { 1f },
                    header = { Spacer(Modifier.weight(1f)) },
                    notices = {},
                    footer = { backdrop ->
                        ComposerProgress(
                            plan = TurnPlan("turn", null, listOf(PlanStep("Step", "inProgress"))),
                            goal = ThreadGoal("Goal", "active", 5, null, 0),
                            backdrop = backdrop,
                        )
                    },
                    timeline = { _, _ -> Box(Modifier.fillMaxSize().background(surface)) },
                )
            }
        }
        val tags = listOf("composer-goal", "composer-plan")
        val light = tags.map { menuColor(it) }
        compose.runOnIdle { surface = Color.Black }
        tags.forEachIndexed { index, tag ->
            val dark = menuColor(tag)
            assertTrue("$tag failed to sample the timeline: ${light[index]} -> $dark", light[index].red - dark.red > .01f)
        }
    }

    @Test
    fun conversationHeaderMenuSamplesTheWholeSceneAboveTheTimeline() {
        var scene by mutableStateOf(Color.White)
        host.setContent {
            CodexTheme(dynamicColor = false) {
                NavigationOverlayHost(modifier = Modifier.fillMaxSize(), sceneModifier = Modifier) {
                    ConversationFrame(
                        footerVisibility = { 0f },
                        header = { Spacer(Modifier.weight(1f)) },
                        notices = {},
                        menu = {
                            val choices = listOf(DropdownItem(text = "Main", selected = true), DropdownItem(text = "Peer"))
                            listOf(DropdownEntry(listOf(DropdownItem(text = "Agent", children = choices))))
                        },
                        timeline = { _, _ -> Box(Modifier.fillMaxSize().background(Color.Gray)) },
                    )
                    // This surface belongs to navigation and is outside the conversation's own backdrop.
                    Box(Modifier.matchParentSize().background(scene))
                }
            }
        }
        compose.onNodeWithContentDescription(app.getString(R.string.conversation_menu)).performClick()
        val light = menuColor(compose.onNodeWithText("Agent"))
        compose.runOnIdle { scene = Color.Black }
        val dark = menuColor(compose.onNodeWithText("Agent"))
        assertTrue("Header menu ignored the window scene: $light -> $dark", light.red - dark.red > .025f)
        assertTrue("The scene obscured the popup material: $dark", dark.red > .03f)
        compose.onNodeWithText("Agent").performClick()
        val darkChild = menuColor(compose.onNodeWithText("Peer"))
        compose.runOnIdle { scene = Color.White }
        val lightChild = menuColor(compose.onNodeWithText("Peer"))
        assertTrue("Secondary menu ignored the window scene: $darkChild -> $lightChild", lightChild.red - darkChild.red > .01f)
    }

    private fun menuColor(tag: String) = menuColor(compose.onNodeWithTag(tag))

    private fun menuColor(node: SemanticsNodeInteraction): Color {
        val pixels = node.captureToImage().toPixelMap()
        var red = 0f
        var green = 0f
        var blue = 0f
        var count = 0
        // Short foreground labels leave the middle columns free of text, checkmarks and chevrons.
        for (y in pixels.height / 3 until pixels.height * 4 / 5 step 3) {
            for (x in pixels.width / 2 until pixels.width * 2 / 3 step 3) {
                val pixel = pixels[x, y]
                red += pixel.red
                green += pixel.green
                blue += pixel.blue
                count++
            }
        }
        return Color(red / count, green / count, blue / count)
    }
}
