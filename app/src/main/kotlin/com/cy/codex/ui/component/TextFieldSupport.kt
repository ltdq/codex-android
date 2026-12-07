package com.cy.codex.ui.component

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged

/** Only the active editor reserves keyboard space, even when other panels contain text fields. */
@Composable
internal fun Modifier.focusedImePadding(): Modifier {
    var focused by remember { mutableStateOf(false) }
    return this.onFocusChanged { focused = it.hasFocus }.focusGroup().then(if (focused) Modifier.imePadding() else Modifier)
}

/** Masks each character without changing the text the app reads back. */
internal object PasswordOutputTransform : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        val count = length
        if (count > 0) replace(0, count, "•".repeat(count))
    }
}

/** Drops everything that is not a digit and stops at [maxLength] characters. */
internal class DigitsInputTransform(
    private val maxLength: Int,
) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        val text = asCharSequence().toString()
        val digits = text.filter(Char::isDigit).take(maxLength)
        if (digits != text) replace(0, length, digits)
    }
}
