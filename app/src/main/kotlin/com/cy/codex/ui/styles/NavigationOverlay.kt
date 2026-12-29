package com.cy.codex.ui.styles

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

private typealias OverlayContent = @Composable BoxScope.(Backdrop) -> Unit

internal val LocalNavigationScene = staticCompositionLocalOf<Backdrop?> { null }

private val LocalNavigationOverlays = staticCompositionLocalOf<SnapshotStateList<State<OverlayContent>>?> { null }

@Composable
internal fun NavigationOverlayHost(
    modifier: Modifier,
    sceneModifier: Modifier,
    scene: LayerBackdrop = rememberLayerBackdrop(backgroundColor = shellSurfaceTones().background),
    compact: Boolean = false,
    menuVisible: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val entries = remember { mutableStateListOf<State<OverlayContent>>() }
    Box(modifier) {
        CompositionLocalProvider(LocalNavigationOverlays provides entries, LocalNavigationScene provides scene) {
            WorkspaceMotion(compact, menuVisible) {
                Box(Modifier.fillMaxSize().layerBackdrop(scene).then(sceneModifier), content = content)
            }
        }
        // The sampled scene and its overlays must be siblings, including during dismissal.
        entries.forEach { entry ->
            key(entry) { entry.value(this, scene) }
        }
    }
}

@Composable
internal fun NavigationOverlay(
    fallbackBackdrop: Backdrop,
    content: @Composable BoxScope.(Backdrop) -> Unit,
) {
    val entries = LocalNavigationOverlays.current
    if (entries == null) {
        Box(Modifier.fillMaxSize()) { content(fallbackBackdrop) }
    } else {
        val entry = rememberUpdatedState(content)
        DisposableEffect(entries, entry) {
            entries.add(entry)
            onDispose { entries.remove(entry) }
        }
    }
}
