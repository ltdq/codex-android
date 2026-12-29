package com.cy.codex.ui.markdown

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cy.codex.R
import com.hrm.codehigh.renderer.CodeBlock
import com.hrm.codehigh.renderer.CodeColors
import com.hrm.codehigh.renderer.CodeLayout
import com.hrm.codehigh.renderer.CodeTypography
import com.hrm.codehigh.renderer.measureCodeBlockSize
import com.hrm.markdown.renderer.MarkdownCodeBlockRenderer
import com.hrm.markdown.renderer.MarkdownCodeBlockRequest
import com.hrm.markdown.renderer.MarkdownMeasuredContent
import com.hrm.markdown.renderer.MarkdownRenderKeys
import com.hrm.markdown.runtime.MarkdownDirectivePlugin
import com.hrm.markdown.runtime.MarkdownPluginRegistrar
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val codePadding = 12.dp
internal val codeLayout =
    CodeLayout(
        shape = GlassShape(16.dp),
        contentPadding = PaddingValues(codePadding),
        lineNumberWidth = 32.dp,
        lineNumberDividerWidth = .5.dp,
        inlineShape = GlassShape(6.dp),
        inlineBorderWidth = 1.dp,
        inlineContentPadding = PaddingValues(horizontal = 5.dp, vertical = 1.dp),
    )

private val codeType =
    CodeTypography().run {
        copy(
            text = text.copy(fontSize = 15.sp, lineHeight = 22.sp),
            language = language.copy(fontSize = 13.sp),
            title = title.copy(fontSize = 14.sp),
        )
    }

internal class TranscriptCode(
    private val colors: CodeColors,
    private val measurer: TextMeasurer,
    private val label: String,
) : MarkdownDirectivePlugin,
    MarkdownCodeBlockRenderer {
    override val id = "transcript-code"

    override fun registerReplacements(registrar: MarkdownPluginRegistrar) {
        registrar.replace(MarkdownRenderKeys.CodeBlock, this)
    }

    override fun prepare(request: MarkdownCodeBlockRequest): MarkdownMeasuredContent {
        val code = request.code.removeSuffix("\n")
        val title = request.title ?: if (request.language.isBlank()) label else ""
        val size =
            measureCodeBlockSize(
                code,
                request.language,
                title,
                showCopyButton = false,
                typography = codeType,
                layout = codeLayout,
                density = request.density,
                textMeasurer = measurer,
            )
        // The native toolbar keeps its language/title. Only replace its copy action so large blocks can be exported.
        val headerHeight = with(request.density) { size.toolbarHeight.toDp() + codePadding * 2 }
        val height = size.height + with(request.density) { codePadding.toPx() }
        return MarkdownMeasuredContent(request.maxWidthPx, height) { modifier ->
            TranscriptCodeBlock(
                source = request.code,
                language = request.language,
                colors = colors,
                modifier = modifier,
                title = title,
                headerHeight = headerHeight,
                showLineNumbers = request.showLineNumbers,
                startLine = request.startLine,
                highlightedLines = request.highlightedLines,
            )
        }
    }
}

@Composable
internal fun TranscriptCodeBlock(
    source: String,
    language: String,
    colors: CodeColors,
    modifier: Modifier = Modifier,
    title: String = "",
    headerHeight: Dp = 44.dp,
    showLineNumbers: Boolean = true,
    startLine: Int = 1,
    highlightedLines: Set<Int> = emptySet(),
) {
    val label = stringResource(R.string.markdown_code)
    val code = remember(source) { source.removeSuffix("\n") }
    Box(modifier.clip(codeLayout.shape).background(colors.background)) {
        CodeBlock(
            code = code,
            modifier = Modifier.padding(top = codePadding),
            language = language,
            title = if (language.isBlank() && title.isBlank()) label else title,
            colors = colors,
            typography = codeType,
            layout = codeLayout,
            showCopyButton = false,
            showLineNumbers = showLineNumbers,
            startLine = startLine,
            highlightedLines = highlightedLines,
        )
        Box(Modifier.align(Alignment.TopEnd).height(headerHeight).padding(end = 4.dp), contentAlignment = Alignment.Center) {
            if (shouldExportText(source)) {
                ExportTextButton(source, "code.txt")
            } else {
                CopyCodeButton(source, label)
            }
        }
    }
}

@Composable
private fun CopyCodeButton(
    code: String,
    label: String,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(code) { mutableStateOf(false) }
    TextButton(
        text = stringResource(if (copied) R.string.markdown_copied else R.string.markdown_copy),
        onClick = {
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, code)))
                copied = true
            }
        },
        colors =
            ButtonDefaults.textButtonColors(
                color = Color.Transparent,
                textColor = MiuixTheme.colorScheme.primary,
            ),
        textStyle = MiuixTheme.textStyles.footnote1,
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    )
}
