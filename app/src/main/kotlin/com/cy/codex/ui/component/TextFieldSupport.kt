package com.cy.codex.ui.component

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer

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
