package com.nexora.desktop

import java.net.Socket
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LocalServerTest {
    @Test
    fun rejectsOutOfRangePorts() {
        val server = LocalServer()
        try {
            assertFailsWith<IllegalArgumentException> { server.start(65_536) }
            assertFailsWith<IllegalArgumentException> { server.start(-1) }
        } finally {
            server.close()
        }
    }

    @Test
    fun servesHealthAndCanRestart() {
        val server = LocalServer()
        try {
            repeat(2) {
                val port = server.start(0)
                val response = Socket("127.0.0.1", port).use { socket ->
                    socket.soTimeout = 2_000
                    socket.getOutputStream().write(
                        """GET /health HTTP/1.1
Host: localhost
Connection: close

""".replace("\n", "\r\n").toByteArray(Charsets.US_ASCII)
                    )
                    socket.getInputStream().bufferedReader().readText()
                }
                assertTrue(response.startsWith("HTTP/1.1 200 OK"))
                assertTrue(response.contains(""""status":"online""""))
                server.close()
            }
        } finally {
            server.close()
        }
    }
}
