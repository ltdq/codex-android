package com.cy.codex.ui.component

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow

/**
 * Adapts the state-based TextField to a hoisted `value`/`onValueChange` pair, so the form, draft
 * and filter state that already drives these screens stays authoritative. Edits flow out through
 * [onValueChange] a frame later; writes from the caller flow back in only when the text actually
 * differs, which keeps the cursor in place while typing.
 */
@Composable
internal fun rememberBoundTextFieldState(
    value: String,
    onValueChange: (String) -> Unit,
): TextFieldState {
    val state = rememberTextFieldState(value)
    val latestValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(value) {
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect {
            if (it != latestValue) latestOnValueChange(it)
        }
    }
    return state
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
