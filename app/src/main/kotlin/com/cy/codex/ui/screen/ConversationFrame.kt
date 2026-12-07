package com.cy.codex.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cy.codex.ui.styles.GlassCard
import com.cy.codex.ui.styles.GlassCardDefaults
import com.cy.codex.ui.styles.ScreenEdgeBlur
import com.cy.codex.ui.styles.shellSurfaceTones
import com.cy.codex.ui.styles.shellWindowInsets
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ConversationFrame(
    modifier: Modifier = Modifier,
    header: @Composable (Backdrop) -> Unit,
    notices: @Composable () -> Unit,
    footer: @Composable (Backdrop) -> Unit = {},
    timeline: @Composable (PaddingValues) -> Unit,
) {
    val background = shellSurfaceTones().background
    val timelineBackdrop = rememberLayerBackdrop(backgroundColor = background)
    val controlsBackdrop = rememberLayerBackdrop(backgroundColor = background)
    val density = LocalDensity.current
    var titleBottomPixels by remember { mutableIntStateOf(0) }
    var topPixels by remember { mutableIntStateOf(0) }
    var bottomPixels by remember { mutableIntStateOf(0) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val top = with(density) { topPixels.toDp() }
        val bottom = with(density) { bottomPixels.toDp() }
        val titleBottom = with(density) { titleBottomPixels.toDp() }
        val edgeHeight = (titleBottom + GlassTopAppBarDefaults.BandOverhang).coerceAtMost(maxHeight / 2)
        // Each layer samples only what is behind it: opaque timeline, blurred edges, then glass controls.
        Box(Modifier.fillMaxSize().layerBackdrop(controlsBackdrop)) {
            Box(Modifier.matchParentSize().layerBackdrop(timelineBackdrop).background(background), contentAlignment = Alignment.Center) {
                timeline(PaddingValues(top = top + 8.dp, bottom = bottom + 8.dp))
            }
            ScreenEdgeBlur(timelineBackdrop, height = edgeHeight)
        }
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 800.dp)
                .fillMaxWidth()
                .onSizeChanged { topPixels = it.height }
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .testTag("conversation-header")
                    .onSizeChanged { titleBottomPixels = it.height }
                    .windowInsetsPadding(shellWindowInsets.only(WindowInsetsSides.Top))
                    .padding(top = 6.dp),
            ) { header(controlsBackdrop) }
            notices()
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 800.dp)
                .fillMaxWidth()
                .onSizeChanged { bottomPixels = it.height }
                .windowInsetsPadding(shellWindowInsets.only(WindowInsetsSides.Bottom)),
        ) { footer(controlsBackdrop) }
    }
}

@Composable
internal fun ConversationTitle(
    title: String,
    subtitle: String,
    backdrop: Backdrop,
    modifier: Modifier,
) {
    GlassCard(style = GlassCardDefaults.style(backdrop), modifier = modifier, cornerRadius = 24.dp) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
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
}
