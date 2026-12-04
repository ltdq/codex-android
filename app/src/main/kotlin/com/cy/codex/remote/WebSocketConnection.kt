package com.cy.codex.remote

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** RFC 6455 framing over an already authenticated, full duplex SSH exec channel. */
class WebSocketConnection(
    private val input: InputStream,
    private val output: OutputStream,
    private val closeTransport: () -> Unit,
    private val random: SecureRandom = SecureRandom(),
) : Closeable {
    private val closed = AtomicBoolean()
    private val writeLock = Any()
    private var frameLimit = DEFAULT_FRAME_BYTES

    @Volatile var lastPongNanos: Long = System.nanoTime()
        private set

    fun handshake() {
        val nonce = ByteArray(16).also(random::nextBytes)
        val key = Base64.getEncoder().encodeToString(nonce)
        val request =
            "GET /rpc HTTP/1.1\r\nHost: codex-app-server\r\n" +
                "Upgrade: websocket\r\nConnection: Upgrade\r\n" +
                "Sec-WebSocket-Key: $key\r\nSec-WebSocket-Version: 13\r\n\r\n"
        synchronized(writeLock) {
            output.write(request.toByteArray(Charsets.US_ASCII))
            output.flush()
        }
        // Reading through the terminator only preserves a frame coalesced with the headers.
        val bytes = ByteArrayOutputStream()
        var tail = 0
        while (tail != 0x0d0a0d0a) {
            val value = readByte()
            bytes.write(value)
            tail = (tail shl 8) or value
            if (bytes.size() > 32_768) throw IOException("WebSocket headers exceed 32 KiB")
        }
        val lines = bytes.toString(Charsets.US_ASCII.name()).split("\r\n")
        if (!lines.first().matches(Regex("HTTP/1\\.[01] 101(?: .*|)"))) {
            throw IOException("WebSocket upgrade rejected: ${lines.first().take(200)}")
        }
        val headers = mutableMapOf<String, String>()
        lines.drop(1).filter(String::isNotBlank).forEach { line ->
            val split = line.indexOf(':')
            if (split <= 0) throw IOException("Invalid WebSocket response header")
            val name = line.substring(0, split).lowercase(Locale.ROOT)
            val value = line.substring(split + 1).trim()
            headers[name] = headers[name]?.let { "$it,$value" } ?: value
        }
        val expected =
            Base64.getEncoder().encodeToString(
                MessageDigest.getInstance("SHA-1").digest(
                    (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII),
                ),
            )
        if (!headers["upgrade"].equals("websocket", true) ||
            headers["connection"]?.split(',')?.none { it.trim().equals("upgrade", true) } != false ||
            headers["sec-websocket-accept"] != expected ||
            headers.containsKey("sec-websocket-extensions") ||
            headers.containsKey("sec-websocket-protocol")
        ) {
            throw IOException("Invalid WebSocket upgrade response")
        }
        headers["x-codex-websocket-max-unfragmented-message-bytes"]?.let {
            val limit = it.toLongOrNull() ?: throw IOException("Invalid WebSocket size limit")
            if (limit <= 0) throw IOException("Invalid WebSocket size limit")
            frameLimit = minOf(limit, DEFAULT_FRAME_BYTES.toLong()).toInt()
        }
    }

    fun sendText(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_MESSAGE_BYTES) { "Outgoing WebSocket message exceeds 64 MiB" }
        synchronized(writeLock) {
            var offset = 0
            do {
                val length = minOf(bytes.size - offset, frameLimit)
                writeFrame(if (offset == 0) 1 else 0, bytes, offset, length, final = offset + length == bytes.size)
                offset += length
            } while (offset < bytes.size)
            output.flush()
        }
    }

    fun ping() = sendControlFrame(9, ByteArray(0))

    /** Single reader only. Control frames may appear between UTF-8 fragments. */
    fun readText(): String {
        var fragments: ByteArrayOutputStream? = null
        while (true) {
            val first = readByte()
            val second = readByte()
            val final = first and 0x80 != 0
            val opcode = first and 0x0f
            if (first and 0x70 != 0 || second and 0x80 != 0) {
                throw IOException("Unexpected WebSocket flags or masked server frame")
            }
            val shortLength = second and 0x7f
            var length = shortLength.toLong()
            if (shortLength == 126) {
                length = ((readByte() shl 8) or readByte()).toLong()
                if (length < 126) throw IOException("Non-canonical WebSocket length")
            } else if (shortLength == 127) {
                length = readByte().toLong()
                if (length and 0x80 != 0L) throw IOException("Invalid WebSocket length")
                repeat(7) { length = (length shl 8) or readByte().toLong() }
                if (length <= 65_535) throw IOException("Non-canonical WebSocket length")
            }
            if (opcode >= 8 && (!final || length > 125)) {
                throw IOException("Invalid WebSocket control frame")
            }
            if (length > MAX_MESSAGE_BYTES ||
                (opcode < 8 && length + (fragments?.size() ?: 0) > MAX_MESSAGE_BYTES)
            ) {
                throw IOException("Incoming WebSocket message exceeds 64 MiB")
            }
            val payload = ByteArray(length.toInt())
            var offset = 0
            while (offset < payload.size) {
                val count = input.read(payload, offset, payload.size - offset)
                if (count < 0) throw EOFException("SSH channel closed during WebSocket frame")
                offset += count
            }
            when (opcode) {
                8 -> {
                    if (payload.size == 1) throw IOException("Invalid WebSocket close frame")
                    if (payload.size >= 2) {
                        val code =
                            ((payload[0].toInt() and 255) shl 8) or
                                (payload[1].toInt() and 255)
                        if (code < 1000 || code in setOf(1004, 1005, 1006, 1015) ||
                            code in 1016..2999 || code >= 5000
                        ) {
                            throw IOException("Invalid WebSocket close code")
                        }
                        decodeUtf8(payload.copyOfRange(2, payload.size))
                    }
                    use {
                        sendControlFrame(8, payload)
                    }
                    throw EOFException("Remote WebSocket closed")
                }

                9 -> {
                    sendControlFrame(10, payload)
                }

                10 -> {
                    lastPongNanos = System.nanoTime()
                }

                1 -> {
                    if (fragments != null) throw IOException("Interleaved WebSocket messages")
                    if (final) return decodeUtf8(payload)
                    fragments = ByteArrayOutputStream().also { it.write(payload) }
                }

                0 -> {
                    val buffer = fragments ?: throw IOException("Unexpected continuation frame")
                    buffer.write(payload)
                    if (final) return decodeUtf8(buffer.toByteArray())
                }

                else -> {
                    throw IOException("Unsupported WebSocket opcode $opcode")
                }
            }
        }
    }

    private fun sendControlFrame(
        opcode: Int,
        payload: ByteArray,
    ) = synchronized(writeLock) {
        writeFrame(opcode, payload, 0, payload.size, final = true)
        output.flush()
    }

    private fun writeFrame(
        opcode: Int,
        payload: ByteArray,
        offset: Int,
        length: Int,
        final: Boolean,
    ) {
        if (closed.get()) throw IOException("WebSocket is closed")
        val mask = ByteArray(4).also(random::nextBytes)
        output.write(if (final) 0x80 or opcode else opcode)
        when {
            length < 126 -> {
                output.write(0x80 or length)
            }

            length <= 65_535 -> {
                output.write(0x80 or 126)
                output.write(length ushr 8)
                output.write(length and 255)
            }

            else -> {
                output.write(0x80 or 127)
                for (shift in 56 downTo 0 step 8) {
                    output.write(((length.toLong() ushr shift) and 255).toInt())
                }
            }
        }
        output.write(mask)
        for (i in 0 until length) {
            payload[offset + i] = (payload[offset + i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        output.write(payload, offset, length)
    }

    override fun close() {
        // Close the SSH socket first, without acquiring the writer lock: a write may be blocked.
        if (closed.compareAndSet(false, true)) closeTransport()
    }

    private fun readByte(): Int =
        input.read().also {
            if (it < 0) throw EOFException("SSH channel closed")
        }

    private fun decodeUtf8(bytes: ByteArray): String =
        Charsets.UTF_8
            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()

    companion object {
        private const val DEFAULT_FRAME_BYTES = 16 * 1024 * 1024
        private const val MAX_MESSAGE_BYTES = 64 * 1024 * 1024
    }
}
