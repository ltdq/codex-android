package com.cy.codex.ui.styles

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.glass.GlassMotion

internal val LocalWorkspaceMotion = staticCompositionLocalOf<WorkspaceMotionState?> { null }
private val LocalMenuVisible = compositionLocalOf { false }
private val travel = BoundsTransform { _, _ -> GlassMotion.springOf(1f, .26f) }

internal sealed interface WorkspaceElement {
    data class ThreadTitle(
        val server: String?,
        val thread: String,
        val recent: Boolean = false,
    ) : WorkspaceElement
}

internal class WorkspaceMotionState(
    val scope: SharedTransitionScope,
) {
    var selectedTitle by mutableStateOf<WorkspaceElement.ThreadTitle?>(null)

    // A thread can be listed in both Projects and Recents at the same time.
    fun titleFor(
        server: String?,
        thread: String,
    ): WorkspaceElement.ThreadTitle =
        selectedTitle?.takeIf { it.server == server && it.thread == thread }
            ?: WorkspaceElement.ThreadTitle(server, thread)
}

@Composable
internal fun WorkspaceMotion(
    compact: Boolean,
    menuVisible: Boolean,
    content: @Composable () -> Unit,
) {
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalWorkspaceMotion provides if (compact) remember(this) { WorkspaceMotionState(this) } else null,
            LocalMenuVisible provides menuVisible,
            content = content,
        )
    }
}

@Composable
internal fun Modifier.workspaceElement(
    key: WorkspaceElement.ThreadTitle?,
    inMenu: Boolean,
): Modifier {
    val scope = LocalWorkspaceMotion.current?.scope ?: return this
    if (key == null) return this
    val visible = LocalMenuVisible.current == inMenu
    return with(scope) {
        val element =
            sharedElementWithCallerManagedVisibility(
                sharedContentState = rememberSharedContentState(key),
                visible = visible,
                boundsTransform = travel,
            )
        element.skipToLookaheadSize()
    }
}
