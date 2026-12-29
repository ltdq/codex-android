package com.cy.codex.ui.screen

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.component.PasswordOutputTransform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val MAX_KEY_BYTES = 128 * 1024

@Stable
internal class PrivateKeyInputState {
    private var bytes by mutableStateOf<ByteArray?>(null)
    val hasKey get() = bytes != null
    val passphrase = TextFieldState()
    var name by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<Int?>(null)
        private set

    fun copyKey() = bytes?.copyOf()

    fun clear() {
        bytes?.fill(0)
        bytes = null
        name = null
        passphrase.clearText()
        error = null
    }

    fun paste(text: CharSequence?) {
        if (text == null) return fail(R.string.connection_clipboard_empty)
        if (text.length > MAX_KEY_BYTES) return fail(R.string.connection_key_too_large)
        if (text.isBlank()) return fail(R.string.connection_clipboard_empty)
        val value =
            text
                .trim()
                .toString()
                .replace("\r\n", "\n")
                .replace('\r', '\n')
        val header = value.substringBefore('\n')
        val footer = value.substringAfterLast('\n')
        val pem =
            header.startsWith("-----BEGIN ") && header.endsWith("PRIVATE KEY-----") &&
                footer == header.replaceFirst("BEGIN ", "END ")
        val putty = header.startsWith("PuTTY-User-Key-File-") && footer.startsWith("Private-MAC:")
        val body = value.substringAfter('\n', "").substringBeforeLast('\n', "")
        if ((!pem && !putty) || body.isBlank()) return fail(R.string.connection_clipboard_invalid)
        select((value + "\n").encodeToByteArray(), null)
    }

    fun select(
        value: ByteArray,
        filename: String?,
    ) {
        if (value.size > MAX_KEY_BYTES || value.isEmpty()) {
            value.fill(0)
            return fail(if (value.isEmpty()) R.string.server_key_unavailable else R.string.connection_key_too_large)
        }
        clear()
        bytes = value
        name = filename
    }

    fun fail(message: Int) {
        clear()
        error = message
    }
}

@Composable
internal fun PrivateKeyInput(
    state: PrivateKeyInputState,
    enabled: Boolean,
) {
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    val clipboard = LocalClipboard.current
    DisposableEffect(state) { onDispose(state::clear) }
    val fileLabel = stringResource(R.string.connection_key_selected)
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    try {
                        val (filename, data) =
                            withContext(Dispatchers.IO) {
                                val filename =
                                    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                                        if (it.moveToFirst()) it.getString(0) else null
                                    }
                                filename to resolver.openInputStream(uri)?.use { it.readNBytes(MAX_KEY_BYTES + 1) }
                            }
                        if (data == null) state.fail(R.string.server_key_unavailable) else state.select(data, filename ?: fileLabel)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        state.fail(R.string.server_key_unavailable)
                    }
                }
            }
        }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = { picker.launch(arrayOf("*/*")) },
            modifier = Modifier.weight(1f),
            insideMargin = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            enabled = enabled,
        ) {
            ClientIcon(ClientGlyph.FILE, Modifier.size(20.dp))
            Text(stringResource(R.string.connection_key), Modifier.padding(start = 6.dp), style = MiuixTheme.textStyles.headline2)
        }
        Button(
            onClick = {
                scope.launch {
                    val data = clipboard.getClipEntry()?.clipData
                    state.paste(data?.getItemAt(0)?.text)
                }
            },
            modifier = Modifier.weight(1f),
            insideMargin = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            enabled = enabled,
        ) {
            ClientIcon(ClientGlyph.PASTE, Modifier.size(20.dp))
            Text(stringResource(R.string.connection_key_paste), Modifier.padding(start = 6.dp), style = MiuixTheme.textStyles.headline2)
        }
    }
    if (state.hasKey) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                state.name ?: stringResource(R.string.connection_key_pasted),
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MiuixTheme.textStyles.body2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconAction(
                glyph = ClientGlyph.CLOSE,
                label = stringResource(R.string.connection_key_clear),
                enabled = enabled,
                onClick = state::clear,
            )
        }
        GlassTextField(
            state = state.passphrase,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            label = stringResource(R.string.connection_passphrase),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            lineLimits = TextFieldLineLimits.SingleLine,
            outputTransformation = PasswordOutputTransform,
        )
    }
    val notify = rememberErrorToast()
    val resources = LocalResources.current
    LaunchedEffect(state.error) {
        state.error?.let {
            notify(resources.getString(it))
            state.clear()
        }
    }
}
