package com.cy.codex.ui.markdown

import com.hrm.markdown.parser.MarkdownParser
import com.hrm.markdown.parser.ast.Document
import java.net.URI
import java.util.LinkedHashMap
import java.util.Locale

internal object TranscriptMarkdown {
    private const val CACHE_CHARACTERS = 500_000
    private const val CACHE_ENTRIES = 48
    private val cache = LinkedHashMap<String, Document>(16, 0.75f, true)
    private var cachedCharacters = 0

    fun parse(source: String): Document {
        synchronized(cache) { cache[source]?.let { return it } }
        // A parser owns the current document. Reusing it would invalidate earlier messages.
        return store(source, MarkdownParser().parse(source))
    }

    fun store(
        source: String,
        document: Document,
    ): Document {
        if (source.length > CACHE_CHARACTERS) return document
        synchronized(cache) {
            if (cache.put(source, document) == null) cachedCharacters += source.length
            while (cachedCharacters > CACHE_CHARACTERS || cache.size > CACHE_ENTRIES) {
                val oldest = cache.entries.iterator()
                cachedCharacters -= oldest.next().key.length
                oldest.remove()
            }
        }
        return document
    }
}

internal class TranscriptStream {
    private val parser = MarkdownParser().apply { beginStream() }
    private var previous = ""

    fun update(
        source: String,
        finished: Boolean = false,
    ): Document {
        if (!source.startsWith(previous)) {
            parser.beginStream()
            previous = ""
        }
        val document = parser.append(source.substring(previous.length))
        previous = source
        return if (finished) TranscriptMarkdown.store(source, parser.endStream()) else document
    }
}

/** Remote file paths must not be opened as Android file URIs. */
internal fun isExternalMarkdownLink(destination: String): Boolean {
    if (destination.any { it.isISOControl() }) return false
    val uri =
        try {
            URI(destination)
        } catch (_: Exception) {
            return false
        }
    return when (uri.scheme?.lowercase(Locale.ROOT)) {
        "http", "https" -> !uri.host.isNullOrEmpty() && uri.userInfo == null
        "mailto" -> !uri.schemeSpecificPart.isNullOrEmpty()
        else -> false
    }
}
