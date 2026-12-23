package com.nexora.desktop

import kotlin.test.Test
import kotlin.test.assertFailsWith

class LocalServerTest {
    @Test
    fun rejectsPrivilegedOrInvalidPorts() {
        val server = LocalServer()
        try {
            assertFailsWith<IllegalArgumentException> { server.start(80) }
            assertFailsWith<IllegalArgumentException> { server.start(65_536) }
        } finally {
            server.close()
        }
    }
}
