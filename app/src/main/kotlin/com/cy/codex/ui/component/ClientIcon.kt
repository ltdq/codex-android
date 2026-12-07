package com.cy.codex.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.LocalContentColor

internal enum class ClientGlyph { PLUS, REFRESH, SEND, STOP, CLOSE, DOWN, BACK, COPY, MORE, AGENTS }

@Composable
internal fun ClientIcon(
    glyph: ClientGlyph,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
) {
    val symbol: VariableSymbol? =
        when (glyph) {
            ClientGlyph.PLUS -> MiuixIcons.Symbol.Add
            ClientGlyph.CLOSE -> MiuixIcons.Symbol.Close1
            ClientGlyph.REFRESH -> MiuixIcons.Symbol.Refresh
            ClientGlyph.SEND -> MiuixIcons.Symbol.Send
            ClientGlyph.BACK -> MiuixIcons.Symbol.Back
            ClientGlyph.COPY -> MiuixIcons.Symbol.Copy
            ClientGlyph.MORE -> MiuixIcons.Symbol.More
            ClientGlyph.AGENTS -> MiuixIcons.Symbol.ExpandList
            ClientGlyph.DOWN, ClientGlyph.STOP -> null
        }
    if (symbol != null) {
        Icon(
            painter = rememberSymbolPainter(symbol),
            contentDescription = null,
            modifier = modifier,
            tint = color,
        )
        return
    }
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            if (glyph == ClientGlyph.STOP) {
                drawRoundRect(color, Offset(5f, 5f), Size(14f, 14f), CornerRadius(2f))
            } else {
                drawLine(color, Offset(6f, 9f), Offset(12f, 15f), 1.7f, StrokeCap.Round)
                drawLine(color, Offset(12f, 15f), Offset(18f, 9f), 1.7f, StrokeCap.Round)
            }
        }
    }
}
