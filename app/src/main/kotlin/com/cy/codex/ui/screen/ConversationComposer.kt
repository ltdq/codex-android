package com.cy.codex.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.component.focusedImePadding
import com.cy.codex.ui.styles.CardCornerRadius
import com.cy.codex.ui.styles.WorkspaceCard
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val ComposerActionSize = 48.dp
private val ComposerInset = 8.dp
internal val ComposerControlRadius = 18.dp

@Composable
internal fun ComposerAction(
    text: String,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    WorkspaceCard(backdrop = backdrop, modifier = modifier.padding(bottom = 4.dp)) {
        Button(
            onClick = onClick,
            enabled = enabled,
            cornerRadius = CardCornerRadius,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            colors =
                ButtonDefaults.buttonColors(
                    color = Color.Transparent,
                    disabledColor = Color.Transparent,
                    contentColor = MiuixTheme.colorScheme.onSurface,
                ),
        ) {
            Text(text, style = MiuixTheme.textStyles.body2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun Composer(
    state: ClientState,
    editor: TextFieldState,
    actions: ClientActions,
    windowHeight: Dp,
    tightHeight: Boolean,
    backdrop: Backdrop,
    modelMenu: ModelMenuState,
) {
    val connected = state.connection == ConnectionStatus.CONNECTED
    val running = state.activeTurnId != null
    val draftLabel = stringResource(R.string.conversation_draft)
    val serverId = state.activeServerId
    val threadId = state.selectedThreadId
    val latestDraft by rememberUpdatedState(state.draft)
    val canSend =
        connected && serverId != null && threadId != null && !state.busy &&
            !state.requiresLogin && !state.resumeFailed && !running && editor.text.isNotBlank()

    LaunchedEffect(editor, state.draft) {
        if (!editor.text.contentEquals(state.draft)) editor.setTextAndPlaceCursorAtEnd(state.draft)
    }
    LaunchedEffect(editor, actions) {
        if (serverId != null && threadId != null) {
            snapshotFlow { editor.text.toString() }.collect { text ->
                if (text != latestDraft) actions.updateDraft(serverId, threadId, text)
            }
        }
    }

    fun submit() {
        if (serverId == null || threadId == null) return
        // A hardware shortcut can arrive before the text collector runs.
        if (!editor.text.contentEquals(state.draft)) actions.updateDraft(serverId, threadId, editor.text.toString())
        actions.sendDraft(serverId, threadId)
    }
    val sendControl: @Composable () -> Unit = {
        val enabled = if (running) connected else canSend
        val label = stringResource(if (running) R.string.conversation_interrupt else R.string.conversation_send)
        IconButton(
            onClick = { if (running) actions.interrupt() else submit() },
            enabled = enabled,
            modifier =
                Modifier.size(ComposerActionSize).semantics {
                    contentDescription = label
                    if (!enabled) disabled()
                },
        ) {
            val ink = MiuixTheme.colorScheme.onSurface
            Box(
                Modifier.size(32.dp).background(if (enabled) ink else ink.copy(alpha = .34f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                ClientIcon(
                    if (running) ClientGlyph.STOP else ClientGlyph.SEND,
                    Modifier.size(if (running) 16.dp else 20.dp),
                    color = MiuixTheme.colorScheme.surface,
                )
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().focusedImePadding(),
        verticalArrangement = Arrangement.spacedBy(-ProgressOverlap),
    ) {
        key(serverId, threadId) {
            ComposerProgress(
                plan = state.plan,
                goal = state.goal,
                backdrop = backdrop,
                modifier = Modifier.weight(1f, fill = false).heightIn(max = (windowHeight / 3).coerceIn(184.dp, 320.dp)),
            )
        }
        WorkspaceCard(
            modifier = Modifier.fillMaxWidth().testTag("conversation-composer-card"),
            backdrop = backdrop,
            cornerRadius = ComposerControlRadius + ComposerInset,
        ) {
            Column(Modifier.fillMaxWidth().padding(ComposerInset)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    key(serverId, threadId) {
                        GlassTextField(
                            state = editor,
                            enabled = serverId != null && threadId != null,
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .heightIn(max = (windowHeight / 4).coerceIn(40.dp, 160.dp))
                                    .semantics { contentDescription = draftLabel }
                                    .onPreviewKeyEvent {
                                        if (it.key == Key.Enter && it.isCtrlPressed &&
                                            it.type == KeyEventType.KeyDown && canSend
                                        ) {
                                            submit()
                                            true
                                        } else {
                                            false
                                        }
                                    },
                            label = stringResource(R.string.conversation_placeholder),
                            useLabelAsPlaceholder = true,
                            insideMargin = DpSize(12.dp, 10.dp),
                            cornerRadius = ComposerControlRadius,
                            textStyle = MiuixTheme.textStyles.body1,
                            colors =
                                GlassTextFieldDefaults
                                    .textFieldColors(backgroundColor = Color.Transparent, borderColor = Color.Transparent),
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                        )
                    }
                    if (tightHeight) {
                        if (state.models.isNotEmpty()) ModelPicker(state, modelMenu, compact = true)
                        sendControl()
                    }
                }
                if (!tightHeight) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        ModelPicker(state, modelMenu, compact = false, modifier = Modifier.weight(1f, fill = false))
                        sendControl()
                    }
                }
            }
        }
    }
}
