package com.cy.codex.ui.component

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import top.yukonga.miuix.kmp.basic.IconButton

@Composable
internal fun NavigationLogo(
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(if (expanded) R.string.nav_collapse_sessions else R.string.nav_expand_sessions)
    IconButton(
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = label },
    ) {
        Crossfade(expanded, animationSpec = tween(140), label = "sidebarIcon") {
            ClientIcon(if (it) ClientGlyph.CLOSE_SIDEBAR else ClientGlyph.SIDEBAR, Modifier.size(25.dp))
        }
    }
}
