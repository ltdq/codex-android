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
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ThreadSummary
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.styles.LocalWorkspaceViewport
import com.cy.codex.ui.styles.NavigationOverlay
import com.cy.codex.ui.styles.PanelShadow
import com.cy.codex.ui.styles.ScreenEdgeBlur
import com.cy.codex.ui.styles.WorkspaceElement
import com.cy.codex.ui.styles.glassStyle
import com.cy.codex.ui.styles.shellSurfaceTones
import com.cy.codex.ui.styles.shellWindowInsets
import com.cy.codex.ui.styles.workspaceElement
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun ConversationFrame(
    modifier: Modifier = Modifier,
    footerVisibility: () -> Float,
    header: @Composable RowScope.(Backdrop) -> Unit,
    menu: @Composable () -> List<DropdownEntry> = { emptyList() },
    notices: @Composable () -> Unit,
    footer: @Composable (Backdrop) -> Unit = {},
    aboveFooter: @Composable (Backdrop) -> Unit = {},
    timeline: @Composable (mainPadding: PaddingValues, agentPadding: PaddingValues) -> Unit,
) {
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val anchor = rememberGlassPopupAnchor()
    val glass = glassStyle
    val menuLabel = stringResource(R.string.conversation_menu)
    val background = shellSurfaceTones().background
    val timelineBackdrop = rememberLayerBackdrop(backgroundColor = background)
    val controlsBackdrop = rememberLayerBackdrop(backgroundColor = background)
    val density = LocalDensity.current
    var topPixels by remember { mutableIntStateOf(0) }
    var footerStackPixels by remember { mutableIntStateOf(0) }
    var bottomPixels by remember { mutableIntStateOf(0) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val layout = LocalWorkspaceViewport.current
        val controls = Modifier.padding(start = layout.start, end = layout.end)
        val top = with(density) { topPixels.toDp() }
        val bottom = with(density) { bottomPixels.toDp() }
        val visibility = footerVisibility()
        val overhang = GlassTopAppBarDefaults.ProgressiveBlurOverhang
        val topBand = (top + overhang).coerceAtMost(maxHeight / 2)
        val sideWidth = 16.dp.coerceAtMost(maxWidth / 8)
        val systemBottom = shellWindowInsets.asPaddingValues().calculateBottomPadding()

        val agentBand = (systemBottom + overhang).coerceAtMost(maxHeight / 2)
        val composerBand = (bottom + overhang).coerceIn(agentBand, maxHeight / 2)

        fun readingPadding(
            bottomObstruction: Dp,
            band: Dp,
        ) = PaddingValues(
            start = layout.start,
            end = layout.end,
            top = maxOf(top, topBand) + 8.dp,
            bottom = maxOf(bottomObstruction, band) + 8.dp,
        )
        // Each layer samples only what is behind it: timeline, blurred edges, then glass controls.
        Box(Modifier.fillMaxSize().layerBackdrop(controlsBackdrop)) {
            Box(Modifier.matchParentSize().layerBackdrop(timelineBackdrop), contentAlignment = Alignment.Center) {
                timeline(readingPadding(bottom, composerBand), readingPadding(systemBottom, agentBand))
            }
            ScreenEdgeBlur(
                timelineBackdrop,
                height = topBand,
                bottomHeight =
                    androidx.compose.ui.unit
                        .lerp(agentBand, composerBand, visibility),
                sideWidth = sideWidth,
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
                    .windowInsetsPadding(shellWindowInsets.only(WindowInsetsSides.Top))
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                header(controlsBackdrop)
                GlassIconButton(
                    onClick = { menuOpen = true },
                    size = GlassTopAppBarDefaults.ButtonSize,
                    backdrop = controlsBackdrop,
                    style = glass,
                    shadow = null,
                    modifier =
                        Modifier
                            .glassPopupAnchor(anchor, cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2, floating = true)
                            .semantics {
                                contentDescription = menuLabel
                                role = Role.DropdownList
                            },
                ) {
                    AgentMenuIcon(Modifier.glassPopupAnchorContent(anchor))
                }
            }
            notices()
        }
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
            GlassIconDropdownMenu(
                show = menuOpen,
                onDismissRequest = { menuOpen = false },
                anchor = anchor,
                entries = menu(),
                collapseOnSelection = true,
                visuals = GlassPopupDefaults.visuals(style = glass, shadow = PanelShadow),
                backdrop = scene,
                anchorContent = { AgentMenuIcon() },
            )
        }
    }
}

@Composable
private fun AgentMenuIcon(modifier: Modifier = Modifier) {
    ClientIcon(ClientGlyph.MORE, Modifier.size(24.dp).then(modifier), color = MiuixTheme.colorScheme.onSurface)
}

@Composable
internal fun PagedConversationTitle(
    pager: PagerState,
    mainTitle: String,
    titleKey: WorkspaceElement.ThreadTitle?,
    mainSubtitle: String,
    agents: List<ThreadSummary>,
    modifier: Modifier,
) {
    val agent = agents.getOrNull(pager.currentPage - 1)
    val subtitle = agent?.let { statusLabel(it.status) } ?: mainSubtitle
    Column(
        modifier
            .testTag("conversation-title")
            .padding(horizontal = 8.dp)
            .graphicsLayer { alpha = 1f - abs(pager.currentPageOffsetFraction) * .5f },
    ) {
        Text(
            agent?.displayName() ?: mainTitle,
            modifier = Modifier.workspaceElement(if (agent == null) titleKey else null, inMenu = false),
            style = MiuixTheme.textStyles.title4,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
