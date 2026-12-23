package com.nexora.desktop

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.time.Instant
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Minimal desktop health server. It deliberately does not pretend to deliver chat messages.
 * Binding to 0.0.0.0 makes it reachable on LAN; firewall rules still apply.
 */
class LocalServer : AutoCloseable {
    private val running = AtomicBoolean(false)
    private val clients = AtomicInteger(0)
    private var workers = newClientExecutor()
    @Volatile private var socket: ServerSocket? = null
    @Volatile private var acceptThread: Thread? = null
    @Volatile private var startInstant: Instant? = null

    @Synchronized
    fun start(requestedPort: Int): Int {
        require(requestedPort in 0..65535) { "Порт должен быть от 0 до 65535" }
        check(!running.get()) { "Сервер уже запущен" }

        // If the preferred port is occupied, let the OS choose an available ephemeral port.
        val bound = try {
            ServerSocket(requestedPort, 32, InetAddress.getByName("0.0.0.0"))
        } catch (_: java.net.BindException) {
            ServerSocket(0, 32, InetAddress.getByName("0.0.0.0"))
        }
        socket = bound
        if (workers.isShutdown) workers = newClientExecutor()
        startInstant = Instant.now()
        running.set(true)
        acceptThread = Thread({ acceptLoop(bound) }, "nexora-accept").apply {
            isDaemon = true
            start()
        }
        return bound.localPort
    }

    private fun acceptLoop(server: ServerSocket) {
        while (running.get() && !server.isClosed) {
            try {
                val peer = server.accept()
                try { workers.execute { handle(peer) } } catch (e: java.util.concurrent.RejectedExecutionException) { peer.close() }
            } catch (e: java.net.SocketException) {
                if (running.get()) System.err.println("NEXORA accept socket error: ${e.message}")
                break
            } catch (e: Exception) {
                System.err.println("NEXORA accept error: ${e.message}")
            }
        }
    }

    private fun handle(peer: Socket) {
        clients.incrementAndGet()
        try {
            peer.use { client ->
                client.soTimeout = 3_000
                val input = client.getInputStream().bufferedReader(Charsets.US_ASCII)
                val requestLine = readBoundedLine(input, 2_048).orEmpty()
                // Bound total header bytes and each line to limit untrusted peer resource use.
                var headerBytes = requestLine.length
                while (headerBytes < 8_192) {
                    val line = readBoundedLine(input, 2_048) ?: break
                    if (line.isEmpty()) break
                    headerBytes += line.length
                }
                require(headerBytes <= 8_192) { "HTTP headers too large" }
                val isHealth = requestLine.startsWith("GET /health ")
                val uptime = startInstant?.let { java.time.Duration.between(it, Instant.now()).seconds } ?: 0
                val body = if (isHealth) {
                    """{"app":"NEXORA","status":"online","version":"0.5.1","uptimeSeconds":$uptime,"clients":${clients.get() - 1}}"""
                } else {
                    """{"error":"not_found"}"""
                }
                val status = if (isHealth) "200 OK" else "404 Not Found"
                val bytes = body.toByteArray(Charsets.UTF_8)
                client.getOutputStream().apply {
                    write("HTTP/1.1 $status\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    write(bytes)
                    flush()
                }
            }
        } catch (e: Exception) {
            System.err.println("NEXORA client request failed: ${e.message}")
        } finally {
            clients.decrementAndGet()
        }
    }

    private fun readBoundedLine(reader: java.io.BufferedReader, limit: Int): String? {
        val result = StringBuilder()
        while (true) {
            val next = reader.read()
            if (next == -1) return if (result.isEmpty()) null else result.toString()
            if (next == 10) return result.toString().removeSuffix("\r")
            if (result.length >= limit) throw java.io.IOException("HTTP line too long")
            result.append(next.toChar())
        }
    }

    // Bound worker threads and queued sockets to protect the desktop host from bursts.
    private fun newClientExecutor() = ThreadPoolExecutor(
        4, 16, 30L, TimeUnit.SECONDS, ArrayBlockingQueue(64),
        { task -> Thread(task, "nexora-client").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()
    )

    override fun close() {
        running.set(false)
        runCatching { socket?.close() }
        socket = null
        acceptThread?.join(1_000)
        acceptThread = null
        workers.shutdownNow()
        startInstant = null
    }
}
