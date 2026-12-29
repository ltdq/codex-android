package com.cy.codex.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AddFolder
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Paste
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Sidebar
import top.yukonga.miuix.kmp.icon.symbol.SidebarCollapse
import top.yukonga.miuix.kmp.icon.symbol.Stop
import top.yukonga.miuix.kmp.icon.symbol.Up
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.LocalContentColor

internal enum class ClientGlyph(
    val symbol: VariableSymbol,
    val rotation: Float = 0f,
    val weight: Float = 420f,
) {
    NEW_PROJECT(MiuixIcons.Symbol.AddFolder),
    NEW_CHAT(MiuixIcons.Symbol.Edit),
    FILE(MiuixIcons.Symbol.Folder),
    PASTE(MiuixIcons.Symbol.Paste),
    SEARCH(MiuixIcons.Symbol.Search),
    REFRESH(MiuixIcons.Symbol.Refresh),
    SEND(MiuixIcons.Symbol.Up),
    STOP(MiuixIcons.Symbol.Stop),
    CLOSE(MiuixIcons.Symbol.Close1),
    EXPAND(MiuixIcons.Symbol.ChevronForward, 90f, 360f),
    SIDEBAR(MiuixIcons.Symbol.Sidebar),
    SETTINGS(MiuixIcons.Symbol.Settings),
    CLOSE_SIDEBAR(MiuixIcons.Symbol.SidebarCollapse),
    BACK(MiuixIcons.Symbol.ChevronBackward),
    COPY(MiuixIcons.Symbol.Copy),
    MORE(MiuixIcons.Symbol.More),
}

@Composable
internal fun ClientIcon(
    glyph: ClientGlyph,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
) {
    Icon(
        painter = rememberSymbolPainter(glyph.symbol, weight = glyph.weight),
        contentDescription = null,
        modifier = modifier.rotate(glyph.rotation),
        tint = color,
    )
}
