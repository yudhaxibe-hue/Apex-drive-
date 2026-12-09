package com.apexdrive.core.transport

import com.apexdrive.core.model.ControllerState
import com.apexdrive.core.model.SecondaryControlsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/**
 * Pure-JDK RFC 6455 binary WebSocket client for ApexDrive :53536 low-latency driving channel.
 * Carries the exact 56-byte APEX binary packet over TCP (tcpNoDelay = true) for USB ADB reverse
 * (`127.0.0.1`) or Wi-Fi fallback, and receives 12-byte `ACK1` RTT replies.
 */
class WsDrivingClient(
    initialHost: String = "",
    private val port: Int = 53536,
    private val sessionIdProvider: () -> Long
) {
    private val sendDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val sendScope = CoroutineScope(SupervisorJob() + sendDispatcher)
    private val rxScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var targetHost: String = initialHost.trim()
    @Volatile private var enabled: Boolean = false
    @Volatile private var currentSocket: Socket? = null
    @Volatile private var currentOut: OutputStream? = null
    @Volatile private var connectionGeneration: Long = 0L
    @Volatile private var lastAckAtMs: Long = 0L

    private val writeLock = Any()
    private val sequenceCounter = AtomicLong(1L)

    private val _telemetry = MutableStateFlow(ConnectionTelemetry(initialHost, port))
    val telemetry: StateFlow<ConnectionTelemetry> = _telemetry.asStateFlow()

    init {
        startConnectionLoop()
    }

    fun setTarget(host: String, isEnabled: Boolean) {
        val cleanHost = host.trim()
        if (cleanHost == targetHost && isEnabled == enabled) return
        targetHost = cleanHost
        enabled = isEnabled
        lastAckAtMs = 0L
        connectionGeneration++
        closeSocket()
        _telemetry.value = ConnectionTelemetry(cleanHost, port, isConnected = false, rttMs = 0, packetsSent = 0L)
    }

    fun sendState(controllerState: ControllerState, secondaryState: SecondaryControlsState) {
        if (!enabled || targetHost.isBlank() || currentOut == null) return
        val seq = sequenceCounter.getAndIncrement()
        val nowMs = System.currentTimeMillis()
        val packet = PacketCodec.encodeStatePacket(
            sessionId = sessionIdProvider(),
            sequence = seq,
            timestampMs = nowMs,
            controllerState = controllerState,
            secondaryState = secondaryState
        )
        sendScope.launch {
            if (sendBinaryFrame(packet)) {
                _telemetry.update { it.copy(packetsSent = it.packetsSent + 1L) }
            }
        }
    }

    fun close() {
        enabled = false
        connectionGeneration++
        closeSocket()
    }

    private fun startConnectionLoop() {
        rxScope.launch {
            while (isActive) {
                val gen = connectionGeneration
                val host = targetHost
                if (!enabled || host.isBlank()) {
                    delay(400L)
                    continue
                }
                try {
                    val socket = Socket()
                    socket.connect(InetSocketAddress(host, port), 1000)
                    socket.tcpNoDelay = true
                    socket.soTimeout = 0

                    val input = BufferedInputStream(socket.getInputStream())
                    val output = socket.getOutputStream()
                    performHandshake(input, output, host, port)

                    if (gen != connectionGeneration || !enabled) {
                        socket.close()
                        continue
                    }

                    currentSocket = socket
                    currentOut = output
                    readFramesLoop(input, gen)
                } catch (_: Exception) {
                    // Reconnect silently
                } finally {
                    closeSocket()
                    _telemetry.update { it.copy(isConnected = false) }
                }
                delay(800L)
            }
        }
    }

    private fun performHandshake(input: BufferedInputStream, output: OutputStream, host: String, port: Int) {
        val keyBytes = ByteArray(16).also { Random.nextBytes(it) }
        val wsKey = Base64.getEncoder().encodeToString(keyBytes)
        val req = buildString {
            append("GET / HTTP/1.1\r\n")
            append("Host: $host:$port\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: $wsKey\r\n")
            append("Sec-WebSocket-Version: 13\r\n\r\n")
        }
        output.write(req.toByteArray(Charsets.UTF_8))
        output.flush()

        val headerBuf = ByteArrayOutputStream()
        var state = 0
        while (state < 4) {
            val b = input.read()
            if (b == -1) throw EOFException("Handshake EOF")
            headerBuf.write(b)
            state = when {
                (state == 0 || state == 2) && b == '\r'.code -> state + 1
                (state == 1 || state == 3) && b == '\n'.code -> state + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (headerBuf.size() > 8192) throw IllegalStateException("Oversized HTTP header")
        }
        val headers = headerBuf.toString("UTF-8")
        if (!headers.contains("101")) {
            throw IllegalStateException("WebSocket upgrade rejected: $headers")
        }
    }

    private fun readFramesLoop(input: BufferedInputStream, gen: Long) {
        while (gen == connectionGeneration && enabled) {
            val b0 = input.read()
            if (b0 == -1) break
            val b1 = input.read()
            if (b1 == -1) break

            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var len = (b1 and 0x7F).toLong()
            if (len == 126L) {
                len = (((input.read() and 0xFF) shl 8) or (input.read() and 0xFF)).toLong()
            } else if (len == 127L) {
                var v = 0L
                for (i in 0 until 8) v = (v shl 8) or (input.read() and 0xFF).toLong()
                len = v
            }
            if (len < 0 || len > 65_536L) break

            val mask = if (masked) ByteArray(4).also { readFully(input, it) } else null
            val payload = ByteArray(len.toInt())
            readFully(input, payload)
            if (mask != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
                }
            }

            when (opcode) {
                0x8 -> break // Close
                0x9 -> sendFrame(0xA, payload) // Pong
                0x2 -> handleAckPayload(payload) // Binary ACK1
            }
        }
    }

    private fun handleAckPayload(payload: ByteArray) {
        if (payload.size >= 12) {
            val bb = ByteBuffer.wrap(payload, 0, payload.size).order(ByteOrder.BIG_ENDIAN)
            val magic = bb.int
            if (magic == 0x41434B31) { // "ACK1"
                val echoedTimestamp = bb.long
                val now = System.currentTimeMillis()
                val rtt = (now - echoedTimestamp).toInt().coerceIn(1, 999)
                lastAckAtMs = now
                _telemetry.update { it.copy(isConnected = true, rttMs = rtt) }
            }
        }
    }

    private fun readFully(input: BufferedInputStream, dest: ByteArray) {
        var off = 0
        while (off < dest.size) {
            val r = input.read(dest, off, dest.size - off)
            if (r == -1) throw EOFException("Unexpected EOF")
            off += r
        }
    }

    private fun sendBinaryFrame(payload: ByteArray): Boolean = sendFrame(0x2, payload)

    private fun sendFrame(opcode: Int, payload: ByteArray): Boolean {
        val out = currentOut ?: return false
        val mask = ByteArray(4).also { Random.nextBytes(it) }
        val header = ByteArrayOutputStream()
        header.write(0x80 or (opcode and 0x0F))
        when {
            payload.size <= 125 -> header.write(0x80 or payload.size)
            payload.size <= 65535 -> {
                header.write(0x80 or 126)
                header.write((payload.size ushr 8) and 0xFF)
                header.write(payload.size and 0xFF)
            }
            else -> return false
        }
        header.write(mask)
        val maskedPayload = ByteArray(payload.size)
        for (i in payload.indices) {
            maskedPayload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        return synchronized(writeLock) {
            try {
                out.write(header.toByteArray())
                out.write(maskedPayload)
                out.flush()
                true
            } catch (_: Exception) {
                closeSocket()
                false
            }
        }
    }

    private fun closeSocket() {
        currentOut = null
        try {
            currentSocket?.close()
        } catch (_: Exception) {
        }
        currentSocket = null
    }
}
