package com.cy.codex.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ThreadSummary
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.styles.CardCornerRadius
import com.cy.codex.ui.styles.LocalConversationLayout
import com.cy.codex.ui.styles.NavigationOverlay
import com.cy.codex.ui.styles.ScreenEdgeBlur
import com.cy.codex.ui.styles.shellSurfaceTones
import com.cy.codex.ui.styles.shellWindowInsets
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

@Composable
internal fun ConversationFrame(
    modifier: Modifier = Modifier,
    footerVisibility: () -> Float,
    header: @Composable RowScope.(Backdrop) -> Unit,
    menu: @Composable (dismiss: () -> Unit) -> Unit,
    notices: @Composable () -> Unit,
    footer: @Composable (Backdrop) -> Unit = {},
    aboveFooter: @Composable (Backdrop) -> Unit = {},
    timeline: @Composable (mainPadding: PaddingValues, agentPadding: PaddingValues) -> Unit,
) {
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val anchor = rememberGlassPopupAnchor()
    val glass = GlassDefaults.style(MiuixTheme.colorScheme.background.luminance() < 0.5f)
    val menuLabel = stringResource(R.string.agent_switch)
    val background = shellSurfaceTones().background
    val timelineBackdrop = rememberLayerBackdrop(backgroundColor = background)
    val controlsBackdrop = rememberLayerBackdrop(backgroundColor = background)
    val density = LocalDensity.current
    var headerPixels by remember { mutableIntStateOf(0) }
    var topPixels by remember { mutableIntStateOf(0) }
    var footerStackPixels by remember { mutableIntStateOf(0) }
    var bottomPixels by remember { mutableIntStateOf(0) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val layout = LocalConversationLayout.current
        val controls = Modifier.padding(start = layout.start, end = layout.end)
        val top = with(density) { topPixels.toDp() }
        val bottom = with(density) { bottomPixels.toDp() }
        val headerHeight = with(density) { headerPixels.toDp() }
        val edgeHeight = (headerHeight + GlassTopAppBarDefaults.BandOverhang).coerceAtMost(maxHeight / 2)
        val sideWidth = 16.dp.coerceAtMost(maxWidth / 8)
        val systemBottom = shellWindowInsets.asPaddingValues().calculateBottomPadding()

        fun readingPadding(bottomObstruction: Dp) =
            PaddingValues(
                start = layout.start,
                end = layout.end,
                top = maxOf(top, edgeHeight) + 8.dp,
                bottom = maxOf(bottomObstruction, edgeHeight, systemBottom) + 8.dp,
            )
        // Each layer samples only what is behind it: opaque timeline, blurred edges, then glass controls.
        Box(Modifier.fillMaxSize().layerBackdrop(controlsBackdrop)) {
            Box(Modifier.matchParentSize().layerBackdrop(timelineBackdrop).background(background), contentAlignment = Alignment.Center) {
                timeline(readingPadding(bottom), readingPadding(0.dp))
            }
            ScreenEdgeBlur(
                timelineBackdrop,
                height = edgeHeight,
                sideWidth = sideWidth,
                verticalFadeLength = GlassTopAppBarDefaults.ProgressiveBlurRadius,
            )
        }
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .then(controls)
                .fillMaxWidth()
                .onSizeChanged { topPixels = it.height }
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .testTag("conversation-header")
                    .onSizeChanged { headerPixels = it.height }
                    .windowInsetsPadding(shellWindowInsets.only(WindowInsetsSides.Top))
                    .padding(start = 4.dp, top = 8.dp, end = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                header(controlsBackdrop)
                GlassIconButton(
                    onClick = { menuOpen = true },
                    size = GlassTopAppBarDefaults.ButtonSize,
                    backdrop = controlsBackdrop,
                    style = glass,
                    modifier =
                        Modifier
                            .glassPopupAnchor(anchor, cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2, floating = true)
                            .semantics { contentDescription = menuLabel },
                ) {
                    AgentMenuIcon(Modifier.glassPopupAnchorContent(anchor))
                }
            }
            notices()
        }
        val visibility = footerVisibility()
        if (visibility > 0f) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .then(controls)
                    .fillMaxWidth()
                    .offset { IntOffset(0, (footerStackPixels * (1f - visibility)).roundToInt()) }
                    .onSizeChanged { footerStackPixels = it.height },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                aboveFooter(controlsBackdrop)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .onSizeChanged { bottomPixels = it.height }
                        .windowInsetsPadding(shellWindowInsets.only(WindowInsetsSides.Bottom))
                        .padding(bottom = layout.bottomMargin),
                ) { footer(controlsBackdrop) }
            }
        }
        NavigationOverlay(controlsBackdrop) { scene ->
            GlassTransformPopup(
                show = menuOpen,
                onDismissRequest = { menuOpen = false },
                anchor = anchor,
                cornerRadius = CardCornerRadius,
                visuals = GlassPopupDefaults.visuals(style = glass),
                backdrop = scene,
                anchorContent = { AgentMenuIcon() },
            ) { menu { menuOpen = false } }
        }
    }
}

@Composable
private fun AgentMenuIcon(modifier: Modifier = Modifier) {
    ClientIcon(ClientGlyph.AGENT_LIST, Modifier.size(28.dp).then(modifier), color = MiuixTheme.colorScheme.onSurface)
}

@Composable
internal fun PagedConversationTitle(
    position: Float,
    mainTitle: String,
    mainSubtitle: String,
    agents: List<ThreadSummary>,
    modifier: Modifier,
) {
    val first = floor(position).toInt()
    Box(modifier.testTag("conversation-title"), contentAlignment = Alignment.CenterStart) {
        for (page in first..first + 1) {
            val distance = abs(page - position).coerceIn(0f, 1f)
            if (page !in 0..agents.size || distance >= 1f) continue
            val agent = agents.getOrNull(page - 1)
            ConversationTitle(
                title = agent?.displayName() ?: mainTitle,
                subtitle = agent?.let { statusLabel(it.status) } ?: mainSubtitle,
                modifier = Modifier.graphicsLayer { alpha = 1f - distance }.blur(8.dp * distance),
            )
        }
    }
}

@Composable
private fun ConversationTitle(
    title: String,
    subtitle: String,
    modifier: Modifier,
) {
    Column(modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
        Text(title, style = MiuixTheme.textStyles.title4, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotBlank()) {
            Text(
                subtitle,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
