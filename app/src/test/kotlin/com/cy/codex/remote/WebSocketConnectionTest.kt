package com.cy.codex.remote

import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom

class WebSocketConnectionTest {
    @Test
    fun serverFrameLimitSplitsUtf8TextAtByteBoundaries() {
        val headers =
            "HTTP/1.1 101 Switching Protocols\r\n" +
                "Upgrade: websocket\r\nConnection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: ICX+Yqv66kxgM0FcWaLWlFLwTAI=\r\n" +
                "x-codex-websocket-max-unfragmented-message-bytes: 2\r\n\r\n"
        val output = ByteArrayOutputStream()
        val unmasked =
            object : SecureRandom() {
                override fun nextBytes(bytes: ByteArray) = bytes.fill(0)
            }
        WebSocketConnection(ByteArrayInputStream(headers.toByteArray()), output, {}, unmasked).use { socket ->
            socket.handshake()
            output.reset()
            socket.sendText("A好B")
            assertArrayEquals(
                byteArrayOf(1, -126, 0, 0, 0, 0, 65, -27, 0, -126, 0, 0, 0, 0, -91, -67, -128, -127, 0, 0, 0, 0, 66),
                output.toByteArray(),
            )
        }
    }
}
