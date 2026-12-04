package com.cy.codex.protocol

import com.cy.codex.remote.WebSocketConnection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream

class RpcClientTest {
    @Test
    fun unresponsiveRequestReportsTransportFailure() {
        val input = PipedInputStream()
        PipedOutputStream(input).use { peer ->
            val socket = WebSocketConnection(input, ByteArrayOutputStream(), peer::close)
            runBlocking {
                RpcClient(socket, this).use { client ->
                    val error =
                        assertThrows(IOException::class.java) {
                            runBlocking { client.request("initialize", timeoutMillis = 50) }
                        }
                    assertTrue(error.message.orEmpty().contains("initialize"))
                }
            }
        }
    }
}
