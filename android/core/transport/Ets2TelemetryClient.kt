package com.apexdrive.core.transport

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.CRC32
import kotlin.random.Random

data class KeymapEntry(
    val actionId: String,
    val label: String,
    val group: String,
    val key: String
)

/**
 * Pure-JDK RFC 6455 WebSocket client for ApexDrive :53537 ETS2 Telemetry & Button Box channel.
 * - Shares exact sessionId with UdpSender (:53535)
 * - Merges 30 Hz deltas + 1 Hz snapshots into SI Ets2TelemetryState
 * - Signs button events with IEEE 802.3 CRC32 and tracks pending ACKs
 */
class Ets2TelemetryClient(
    initialHost: String = "",
    private val port: Int = 53537,
    private val sessionIdProvider: () -> Long
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val merger = DeltaTelemetryMerger()
    private val seqCounter = AtomicLong(1L)

    @Volatile private var targetHost: String = initialHost.trim()
    @Volatile private var currentSocket: Socket? = null
    @Volatile private var currentOut: OutputStream? = null
    @Volatile private var connectionGeneration: Long = 0L

    private val writeLock = Any()
    private val pendingBySeq = ConcurrentHashMap<Long, String>()

    private val _telemetry = MutableStateFlow(Ets2TelemetryState())
    val telemetry: StateFlow<Ets2TelemetryState> = _telemetry.asStateFlow()

    private val _pendingButtons = MutableStateFlow<Set<String>>(emptySet())
    val pendingButtons: StateFlow<Set<String>> = _pendingButtons.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _incomingDashJson = MutableStateFlow<String?>(null)
    val incomingDashJson: StateFlow<String?> = _incomingDashJson.asStateFlow()

    private val _keymapEntries = MutableStateFlow<List<KeymapEntry>>(emptyList())
    val keymapEntries: StateFlow<List<KeymapEntry>> = _keymapEntries.asStateFlow()

    init {
        startConnectionLoop()
    }

    fun setHost(host: String) {
        val clean = host.trim()
        if (clean == targetHost) return
        targetHost = clean
        connectionGeneration++
        closeSocket()
        merger.reset()
        _telemetry.value = Ets2TelemetryState(wsConnected = false)
    }

    fun clearIncomingDash() {
        _incomingDashJson.value = null
    }

    fun getMinMax(key: String): Pair<Float, Float>? = merger.getMinMax(key)

    fun sendButtonEvent(buttonId: String, action: String = "tap"): Boolean {
        val seq = seqCounter.getAndIncrement()
        val sessionId = sessionIdProvider().toULong().toString()
        val canonical = "1|btn|$sessionId|$seq|$buttonId|$action"
        val crc = computeCrc32(canonical)

        val json = JSONObject().apply {
            put("v", 1)
            put("type", "btn")
            put("sessionId", sessionId)
            put("seq", seq)
            put("buttonId", buttonId)
            put("action", action)
            put("ts", System.currentTimeMillis())
            put("crc32", crc)
        }.toString()

        pendingBySeq[seq] = buttonId
        refreshPendingButtons()

        scope.launch {
            val ok = sendTextFrame(json)
            if (!ok) {
                pendingBySeq.remove(seq)
                refreshPendingButtons()
                _statusBanner.value = "Companion telemetry (:53537) offline — pair Windows or Mac host"
            }
        }
        return true
    }

    fun sendReleaseAll() {
        val seq = seqCounter.getAndIncrement()
        val sessionId = sessionIdProvider().toULong().toString()
        val canonical = "1|release_all|$sessionId|$seq||"
        val crc = computeCrc32(canonical)

        val json = JSONObject().apply {
            put("v", 1)
            put("type", "release_all")
            put("sessionId", sessionId)
            put("seq", seq)
            put("ts", System.currentTimeMillis())
            put("crc32", crc)
        }.toString()

        scope.launch { sendTextFrame(json) }
    }

    fun sendMouseMove(dx: Double, dy: Double) {
        val sessionId = sessionIdProvider().toULong().toString()
        val json = JSONObject().apply {
            put("v", 1)
            put("type", "mouse_move")
            put("sessionId", sessionId)
            put("dx", dx)
            put("dy", dy)
        }.toString()
        scope.launch { sendTextFrame(json) }
    }

    fun sendMouseClick(button: String = "left", action: String = "tap") {
        val sessionId = sessionIdProvider().toULong().toString()
        val json = JSONObject().apply {
            put("v", 1)
            put("type", "mouse_click")
            put("sessionId", sessionId)
            put("button", button)
            put("action", action)
        }.toString()
        scope.launch { sendTextFrame(json) }
    }

    fun sendMouseScroll(dx: Double, dy: Double) {
        val sessionId = sessionIdProvider().toULong().toString()
        val json = JSONObject().apply {
            put("v", 1)
            put("type", "mouse_scroll")
            put("sessionId", sessionId)
            put("dx", dx)
            put("dy", dy)
        }.toString()
        scope.launch { sendTextFrame(json) }
    }

    fun sendTransmissionMode(mode: String) {
        val sessionId = sessionIdProvider().toULong().toString()
        val json = JSONObject().apply {
            put("v", 1)
            put("type", "set_transmission")
            put("sessionId", sessionId)
            put("mode", mode)
        }.toString()
        scope.launch { sendTextFrame(json) }
    }

    fun requestKeymap() {
        val sessionId = sessionIdProvider().toULong().toString()
        val json = JSONObject().apply {
            put("v", 1)
            put("type", "keymap_get")
            put("sessionId", sessionId)
        }.toString()
        scope.launch { sendTextFrame(json) }
    }

    fun setKeymapBinding(actionId: String, key: String) {
        val sessionId = sessionIdProvider().toULong().toString()
        val json = JSONObject().apply {
            put("v", 1)
            put("type", "keymap_set")
            put("sessionId", sessionId)
            put("actionId", actionId)
            put("key", key)
        }.toString()
        scope.launch { sendTextFrame(json) }
    }

    fun resetKeymap() {
        val sessionId = sessionIdProvider().toULong().toString()
        val json = JSONObject().apply {
            put("v", 1)
            put("type", "keymap_reset")
            put("sessionId", sessionId)
        }.toString()
        scope.launch { sendTextFrame(json) }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    private fun refreshPendingButtons() {
        _pendingButtons.value = pendingBySeq.values.toSet()
    }

    private fun startConnectionLoop() {
        scope.launch {
            while (isActive) {
                val gen = connectionGeneration
                val host = targetHost
                if (host.isBlank()) {
                    delay(900L)
                    continue
                }
                try {
                    val socket = Socket()
                    socket.connect(InetSocketAddress(host, port), 1500)
                    socket.tcpNoDelay = true
                    socket.soTimeout = 0

                    val input = BufferedInputStream(socket.getInputStream())
                    val output = socket.getOutputStream()
                    performHandshake(input, output, host, port)

                    if (gen != connectionGeneration) {
                        socket.close()
                        continue
                    }

                    currentSocket = socket
                    currentOut = output
                    _telemetry.value = _telemetry.value.copy(wsConnected = true)

                    readFramesLoop(input, gen)
                } catch (_: Exception) {
                    // Reconnect silently
                } finally {
                    closeSocket()
                    pendingBySeq.clear()
                    refreshPendingButtons()
                    _telemetry.value = _telemetry.value.copy(wsConnected = false, sdkActive = false)
                }
                delay(1800L)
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
        while (gen == connectionGeneration) {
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
            if (len < 0 || len > 1_000_000L) break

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
                0x1 -> handleTextMessage(String(payload, Charsets.UTF_8))
            }
        }
    }

    private fun handleTextMessage(text: String) {
        val next = merger.applyMessage(text, wsConnected = true)
        if (next != null) {
            _telemetry.value = next
            return
        }
        val obj = try { JSONObject(text) } catch (_: Exception) { return }
        val v = obj.optInt("v", 0)
        val type = obj.optString("type")
        if (v == 1 && type == "btn_ack") {
            val seq = obj.optLong("seq", -1L)
            pendingBySeq.remove(seq)
            refreshPendingButtons()
            val status = obj.optString("status")
            val reason = obj.optString("reason")
            if (status == "blocked" || status == "invalid") {
                _statusBanner.value = reason.ifEmpty { "Button action $status" }
            }
        } else if (v == 1 && type == "dash_push") {
            val profileObj = obj.optJSONObject("profile")
            if (profileObj != null) {
                _incomingDashJson.value = profileObj.toString()
                val layoutId = obj.optString("layoutId", profileObj.optString("id", ""))
                val rev = obj.optInt("rev", 1)
                val ack = JSONObject().apply {
                    put("v", 1)
                    put("type", "dash_ack")
                    put("layoutId", layoutId)
                    put("rev", rev)
                    put("status", "applied")
                }.toString()
                scope.launch { sendTextFrame(ack) }
            }
        } else if (v == 1 && (type == "keymap_state" || type == "keymap" || type == "keymap_data")) {
            val arr = obj.optJSONArray("actions") ?: obj.optJSONArray("bindings") ?: obj.optJSONArray("entries")
            val actionsObj = if (arr == null) obj.optJSONObject("actions") else null
            val parsed = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val aid = item.optString("actionId", "").ifBlank { item.optString("id", "") }
                        if (aid.isNotBlank()) {
                            val lbl = item.optString("label", "").ifBlank { item.optString("Label", aid) }
                            val grp = item.optString("group", "").ifBlank { item.optString("Group", "GENERAL") }
                            val keyStr = item.optString("key", "").ifBlank { item.optString("Key", "") }
                            add(KeymapEntry(actionId = aid, label = lbl, group = grp, key = keyStr))
                        }
                    }
                } else if (actionsObj != null) {
                    val keys = actionsObj.keys()
                    while (keys.hasNext()) {
                        val aid = keys.next()
                        val item = actionsObj.optJSONObject(aid) ?: continue
                        if (aid.isNotBlank()) {
                            val lbl = item.optString("label", "").ifBlank { item.optString("Label", aid) }
                            val grp = item.optString("group", "").ifBlank { item.optString("Group", "GENERAL") }
                            val keyStr = item.optString("key", "").ifBlank { item.optString("Key", "") }
                            add(KeymapEntry(actionId = aid, label = lbl, group = grp, key = keyStr))
                        }
                    }
                }
            }
            if (parsed.isNotEmpty()) {
                _keymapEntries.value = parsed
            }
        }
    }

    private fun sendTextFrame(text: String): Boolean = sendFrame(0x1, text.toByteArray(Charsets.UTF_8))

    private fun sendFrame(opcode: Int, payload: ByteArray): Boolean {
        val out = currentOut ?: return false
        return try {
            synchronized(writeLock) {
                val frame = encodeClientWsFrame(opcode, payload)
                out.write(frame)
                out.flush()
            }
            true
        } catch (_: Exception) {
            closeSocket()
            false
        }
    }

    private fun readFully(input: BufferedInputStream, dest: ByteArray) {
        var offset = 0
        while (offset < dest.size) {
            val n = input.read(dest, offset, dest.size - offset)
            if (n == -1) throw EOFException("Unexpected EOF")
            offset += n
        }
    }

    private fun closeSocket() {
        try { currentSocket?.close() } catch (_: Exception) {}
        currentSocket = null
        currentOut = null
    }

    fun close() {
        connectionGeneration++
        closeSocket()
        scope.cancel()
    }

    companion object {
        fun computeCrc32(text: String): Long {
            val crc = CRC32()
            val bytes = text.toByteArray(Charsets.UTF_8)
            crc.update(bytes, 0, bytes.size)
            return crc.value
        }

        fun encodeClientWsFrame(opcode: Int, payload: ByteArray): ByteArray {
            val mask = Random.nextBytes(4)
            val headerSize = when {
                payload.size < 126 -> 2
                payload.size <= 65535 -> 4
                else -> 10
            }
            val out = ByteArray(headerSize + 4 + payload.size)
            out[0] = (0x80 or (opcode and 0x0F)).toByte()
            var idx = 2
            when {
                payload.size < 126 -> out[1] = (0x80 or payload.size).toByte()
                payload.size <= 65535 -> {
                    out[1] = (0x80 or 126).toByte()
                    out[2] = ((payload.size ushr 8) and 0xFF).toByte()
                    out[3] = (payload.size and 0xFF).toByte()
                    idx = 4
                }
                else -> {
                    out[1] = (0x80 or 127).toByte()
                    val len64 = payload.size.toLong()
                    for (i in 0 until 8) out[2 + i] = ((len64 ushr (56 - i * 8)) and 0xFF).toByte()
                    idx = 10
                }
            }
            System.arraycopy(mask, 0, out, idx, 4)
            idx += 4
            for (i in payload.indices) {
                out[idx + i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            }
            return out
        }
    }
}
