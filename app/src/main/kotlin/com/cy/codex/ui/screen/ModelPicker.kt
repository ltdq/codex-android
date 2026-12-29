package com.cy.codex.ui.screen

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ModelOption
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.styles.glassStyle
import com.cy.codex.ui.styles.shellWindowInsets
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassSecondaryPopup
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal class ModelMenuState {
    var open by mutableStateOf(false)
    var anchor by mutableStateOf(Rect.Zero)
    var effortOpen by mutableStateOf(false)
    var effortAnchor by mutableStateOf(Rect.Zero)
    var primaryBounds by mutableStateOf(Rect.Zero)
    var pendingModel by mutableStateOf<ModelOption?>(null)

    fun dismiss() {
        open = false
        effortOpen = false
    }
}

internal fun ClientState.canChooseModel() =
    connection == ConnectionStatus.CONNECTED && activeTurnId == null && !busy && !resumeFailed && models.isNotEmpty()

private fun ClientState.currentModel() =
    if (selectedModel == null) models.firstOrNull { it.isDefault } else models.firstOrNull { it.id == selectedModel }

@Composable
private fun effortLabel(effort: String): String =
    when (effort) {
        "none" -> stringResource(R.string.effort_none)
        "minimal" -> stringResource(R.string.effort_minimal)
        "low" -> stringResource(R.string.effort_low)
        "medium" -> stringResource(R.string.effort_medium)
        "high" -> stringResource(R.string.effort_high)
        "xhigh" -> stringResource(R.string.effort_xhigh)
        "max" -> stringResource(R.string.effort_max)
        "ultra" -> stringResource(R.string.effort_ultra)
        "persistent" -> stringResource(R.string.effort_persistent)
        else -> effort
    }

@Composable
internal fun ModelPicker(
    state: ClientState,
    menu: ModelMenuState,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val model = state.currentModel()
    val modelName = model?.label ?: state.selectedModel ?: stringResource(R.string.conversation_default_model)
    val effort = state.selectedEffort ?: model?.defaultEffort
    val enabled = state.canChooseModel()
    val label = stringResource(R.string.conversation_model_settings)
    Row(
        modifier
            .then(if (compact) Modifier.widthIn(max = 152.dp) else Modifier)
            .onGloballyPositioned { menu.anchor = it.boundsInWindow() }
            .testTag("model-trigger")
            .semantics { contentDescription = label }
            .squircleClip(ComposerControlRadius)
            .clickable(enabled = enabled, role = Role.DropdownList, onClickLabel = label) { menu.open = true }
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        Text(
            modelName,
            modifier = Modifier.weight(1f, fill = false),
            style = if (compact) MiuixTheme.textStyles.body2 else MiuixTheme.textStyles.body1,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (effort != null) {
            Text(
                effortLabel(effort),
                style = MiuixTheme.textStyles.footnote1,
                color = if (enabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (enabled) {
            ClientIcon(ClientGlyph.EXPAND, Modifier.size(16.dp), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}

@Composable
internal fun BoxScope.ModelMenuPopup(
    state: ClientState,
    actions: ClientActions,
    menu: ModelMenuState,
    backdrop: Backdrop,
) {
    val selectedModel = state.currentModel()
    val visuals =
        GlassPopupDefaults.visuals(
            style = glassStyle,
            shadow = null,
        )
    var primaryCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // A strength menu samples both the page and the model panel underneath it.
    val strengthBackdrop =
        rememberLayerBackdrop(
            onDrawUnderlay = {
                primaryCoordinates?.takeIf { it.isAttached }?.let {
                    with(backdrop) { drawBackdrop(this@rememberLayerBackdrop, it) }
                }
            },
        )
    val density = LocalDensity.current
    var host by remember { mutableStateOf(Rect.Zero) }
    var effortHeight by remember { mutableStateOf(0.dp) }
    val lip = 8.dp
    val safeMargin = GlassPopupDefaults.SafeMargin
    val primary = menu.primaryBounds
    val statusTop = shellWindowInsets.asPaddingValues().calculateTopPadding()
    val safeTop = maxOf(with(density) { host.top.toDp() }, statusTop) + safeMargin
    val panelBottom = with(density) { menu.anchor.top.toDp() } - 8.dp
    // Miuix aligns a bottom popup to the anchor's lower edge. Limit only the panel's
    // placement area so the trigger stays visible and the outside tap layer stays full-size.
    val bottomPadding = (with(density) { host.bottom.toDp() } - panelBottom - safeMargin).coerceAtLeast(0.dp)
    val maxEffortHeight = (panelBottom - safeTop - lip).coerceIn(0.dp, GlassPopupDefaults.MaxHeight)
    val frontTop =
        with(density) {
            minOf(primary.top.toDp() + lip, panelBottom - effortHeight.coerceAtMost(maxEffortHeight)).coerceAtLeast(safeTop + lip).toPx()
        }
    val stacked by animateFloatAsState(if (menu.effortOpen) 1f else 0f, spring(stiffness = 500f), label = "model-menu-stack")
    val stackScale = 1f - .06f * stacked
    val primaryWidth = with(density) { primary.width.toDp() }
    val rearWidth = primaryWidth * stackScale
    val showingStack = menu.pendingModel != null && menu.open
    var modelBounds by remember { mutableStateOf(Rect.Zero) }
    Box(Modifier.matchParentSize().imePadding().onGloballyPositioned { host = it.boundsInWindow() }) {
        val capturePrimary =
            if (menu.pendingModel != null) {
                Modifier.onGloballyPositioned { primaryCoordinates = it }.layerBackdrop(strengthBackdrop)
            } else {
                Modifier
            }
        Box(Modifier.matchParentSize().then(capturePrimary)) {
            GlassPopup(
                show = menu.open,
                onDismissRequest = menu::dismiss,
                anchorBounds = if (showingStack) menu.anchor.copy(left = primary.left, right = primary.right) else menu.anchor,
                horizontalAlignment = if (showingStack) Alignment.CenterHorizontally else Alignment.End,
                sizing = if (showingStack) GlassPopupSizing(minWidth = rearWidth, maxWidth = rearWidth) else GlassPopupSizing(),
                backdrop = backdrop,
                visuals = visuals,
                contentPadding = PaddingValues(0.dp),
                modifier =
                    Modifier
                        .padding(bottom = bottomPadding)
                        .graphicsLayer {
                            if (!primary.isEmpty && size.height > 0) {
                                transformOrigin = TransformOrigin(.5f, (primary.top - host.top) / size.height)
                                scaleY = stackScale
                                translationY = (frontTop - lip.toPx() - primary.top) * stacked
                            }
                        },
            ) {
                Box(Modifier.fillMaxWidth().testTag("model-menu-surface").onGloballyPositioned { modelBounds = it.boundsInWindow() }) {
                    Column(Modifier.fillMaxWidth().testTag("model-menu").padding(vertical = GlassPopupDefaults.ContentPaddingVertical)) {
                        state.models.forEach { option ->
                            var row by remember(option.id) { mutableStateOf(Rect.Zero) }
                            val selected = option.id == selectedModel?.id
                            val strength = if (selected) state.selectedEffort ?: option.defaultEffort else null
                            val summary =
                                when {
                                    strength != null -> effortLabel(strength)
                                    option.isDefault -> stringResource(R.string.conversation_default_model)
                                    else -> null
                                }
                            GlassPopupItem(
                                text = option.label,
                                selected = selected,
                                summary = summary,
                                showArrow = option.efforts.isNotEmpty(),
                                modifier =
                                    Modifier
                                        .revealSelection(
                                            menu.open && selected,
                                        ).onGloballyPositioned { row = it.boundsInWindow() },
                                onClick = {
                                    if (option.efforts.isEmpty()) {
                                        if (!selected) actions.selectModel(option.id)
                                        menu.dismiss()
                                    } else {
                                        menu.primaryBounds = modelBounds
                                        menu.effortAnchor = row
                                        menu.pendingModel = option
                                        menu.effortOpen = true
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        menu.pendingModel?.let { option ->
            val settledAnchor =
                menu.effortAnchor
                    .copy(left = primary.left, right = primary.right)
                    .translate(0f, (frontTop - menu.effortAnchor.top) * stacked.coerceIn(0f, 1f))
            GlassSecondaryPopup(
                show = menu.effortOpen,
                onDismissRequest = { menu.effortOpen = false },
                onDismissFinished = { menu.pendingModel = null },
                anchorBounds = settledAnchor,
                backdrop = strengthBackdrop,
                visuals = visuals,
                sizing = GlassPopupSizing(minWidth = primaryWidth, maxWidth = primaryWidth, maxHeight = maxEffortHeight),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.padding(bottom = bottomPadding),
            ) {
                Box(Modifier.fillMaxWidth().testTag("effort-menu-surface")) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .testTag("effort-menu")
                            .onSizeChanged { effortHeight = with(density) { it.height.toDp() } }
                            .padding(vertical = GlassPopupDefaults.ContentPaddingVertical),
                    ) {
                        GlassPopupItem(
                            text = stringResource(R.string.conversation_pick_effort),
                            summary = option.label,
                            icon = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                            onClick = { menu.effortOpen = false },
                        )
                        HorizontalDivider(
                            modifier =
                                Modifier.padding(
                                    horizontal = GlassPopupDefaults.DividerPaddingHorizontal,
                                    vertical = GlassPopupDefaults.DividerPaddingVertical,
                                ),
                            thickness = GlassPopupDefaults.DividerThickness,
                        )
                        val checked = state.selectedEffort.takeIf { selectedModel?.id == option.id } ?: option.defaultEffort
                        option.efforts.forEach { effort ->
                            GlassPopupItem(
                                text = effortLabel(effort),
                                selected = effort == checked,
                                modifier = Modifier.revealSelection(menu.effortOpen && effort == checked),
                                summary = if (effort == option.defaultEffort) stringResource(R.string.effort_default) else null,
                                onClick = {
                                    if (selectedModel?.id != option.id) actions.selectModel(option.id)
                                    actions.selectEffort(effort)
                                    menu.dismiss()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.revealSelection(selected: Boolean): Modifier {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) {
        if (selected) {
            withFrameNanos { }
            requester.bringIntoView()
        }
    }
    return bringIntoViewRequester(requester)
}
