package com.cy.codex.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.defaultTextStyles
import top.yukonga.miuix.kmp.utils.MiuixIndication

private val CodexTextStyles =
    defaultTextStyles().run {
        copy(
            title2 = title2.copy(lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
            title3 = title3.copy(lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
            title4 = title4.copy(lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
            headline1 = headline1.copy(lineHeight = 24.sp, fontWeight = FontWeight.Medium),
            headline2 = headline2.copy(lineHeight = 22.sp, fontWeight = FontWeight.Medium),
            subtitle = subtitle.copy(lineHeight = 20.sp, fontWeight = FontWeight.Medium),
            paragraph = paragraph.copy(lineHeight = 26.sp),
            body1 = body1.copy(lineHeight = 22.sp),
            body2 = body2.copy(lineHeight = 20.sp),
            footnote1 = footnote1.copy(lineHeight = 18.sp),
            button = button.copy(fontWeight = FontWeight.Medium),
        )
    }

@Composable
fun CodexTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val controller =
        remember(darkTheme, dynamicColor) {
            ThemeController(
                colorSchemeMode = if (dynamicColor) ColorSchemeMode.MonetSystem else ColorSchemeMode.System,
                isDark = darkTheme,
            )
        }
    MiuixTheme(controller = controller, textStyles = CodexTextStyles) {
        val ink = MiuixTheme.colorScheme.onSurface
        val feedback = remember(ink) { MiuixIndication(color = ink, pressAlpha = .018f, hoverAlpha = .035f, focusAlpha = .08f) }
        CompositionLocalProvider(LocalIndication provides feedback, content = content)
    }
}
