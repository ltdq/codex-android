package com.cy.codex.ui.markdown

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.cy.codex.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.TextButton
import java.io.IOException

// Android passes clipboard text through Binder's shared transaction buffer.
internal fun shouldExportText(text: String): Boolean = text.length > 100_000

@Composable
internal fun ExportTextButton(
    text: String,
    fileName: String,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<String?>(null) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            val contents = pending ?: text
            pending = null
            if (uri != null) {
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException(uri.toString())
                            stream.bufferedWriter().use { it.write(contents) }
                        }
                    } catch (failure: IOException) {
                        Toast
                            .makeText(
                                context,
                                resources.getString(R.string.markdown_save_failed, failure.localizedMessage),
                                Toast.LENGTH_LONG,
                            ).show()
                    } catch (failure: SecurityException) {
                        Toast
                            .makeText(
                                context,
                                resources.getString(R.string.markdown_save_failed, failure.localizedMessage),
                                Toast.LENGTH_LONG,
                            ).show()
                    }
                }
            }
        }
    TextButton(
        text = stringResource(R.string.markdown_save_text),
        onClick = {
            pending = text
            launcher.launch(fileName)
        },
    )
}
