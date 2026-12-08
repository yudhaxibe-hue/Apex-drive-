package com.apexdrive.core.transport

import com.apexdrive.core.model.ControllerState
import com.apexdrive.core.model.SecondaryControlsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

data class ConnectionTelemetry(
    val targetHost: String = "",
    val targetPort: Int = 53535,
    val isConnected: Boolean = false,
    val rttMs: Int = 0,
    val packetsSent: Long = 0L
)

class UdpSender(
    initialHost: String = "",
    initialPort: Int = 53535
) {
    private val sendDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + sendDispatcher)
    private val rxScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var targetHost: String = initialHost
    @Volatile private var targetPort: Int = initialPort
    @Volatile private var socket: DatagramSocket? = null
    @Volatile private var targetAddress: InetAddress? = null
    @Volatile private var lastAckAtMs: Long = 0L

    private val sequenceCounter = AtomicLong(1L)
    @Volatile private var sessionId: Long = generateSessionId()

    private val _telemetry = MutableStateFlow(ConnectionTelemetry(initialHost, initialPort))
    val telemetry: StateFlow<ConnectionTelemetry> = _telemetry.asStateFlow()

    init {
        reconnect(initialHost, initialPort)
    }

    private fun generateSessionId(): Long {
        val randomBits = kotlin.random.Random.nextLong()
        return if (randomBits == 0L) 0x4150455800010001L else randomBits
    }

    fun getTargetHost(): String = targetHost
    fun getTargetPort(): Int = targetPort
    fun getSessionId(): Long = sessionId

    fun reconnect(host: String, port: Int) {
        val cleanHost = host.trim()
        targetHost = cleanHost
        targetPort = port
        lastAckAtMs = 0L
        sessionId = generateSessionId()
        sequenceCounter.set(1L)
        _telemetry.value = ConnectionTelemetry(cleanHost, port, isConnected = false, rttMs = 0, packetsSent = 0L)

        scope.launch {
            try {
                socket?.close()
                socket = null
                targetAddress = null
                if (cleanHost.isEmpty()) return@launch
                val newSocket = DatagramSocket()
                newSocket.soTimeout = 500
                socket = newSocket
                targetAddress = InetAddress.getByName(cleanHost)
                startAckListener(newSocket)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun startAckListener(listeningSocket: DatagramSocket) {
        rxScope.launch {
            val buf = ByteArray(64)
            val pkt = DatagramPacket(buf, buf.size)
            while (!listeningSocket.isClosed) {
                try {
                    listeningSocket.receive(pkt)
                    if (pkt.length >= 12) {
                        val bb = ByteBuffer.wrap(pkt.data, 0, pkt.length).order(ByteOrder.BIG_ENDIAN)
                        val magic = bb.int
                        if (magic == 0x41434B31) { // "ACK1"
                            val echoedTimestamp = bb.long
                            val now = System.currentTimeMillis()
                            val rtt = (now - echoedTimestamp).toInt().coerceIn(1, 999)
                            lastAckAtMs = now
                            _telemetry.update {
                                it.copy(
                                    isConnected = true,
                                    rttMs = rtt
                                )
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Timeout or closed socket; refresh connection liveness
                    val now = System.currentTimeMillis()
                    if (lastAckAtMs > 0 && (now - lastAckAtMs) > 1500L) {
                        _telemetry.update { cur ->
                            if (cur.isConnected) cur.copy(isConnected = false) else cur
                        }
                    }
                }
            }
        }
    }

    fun sendState(
        state: ControllerState,
        secondaryState: SecondaryControlsState = SecondaryControlsState()
    ) {
        scope.launch {
            try {
                val sock = socket ?: return@launch
                val addr = targetAddress ?: return@launch
                val seq = sequenceCounter.getAndIncrement()
                val now = System.currentTimeMillis()

                val bytes = PacketCodec.encodeStatePacket(
                    sessionId = sessionId,
                    sequence = seq,
                    timestampMs = now,
                    controllerState = state,
                    secondaryState = secondaryState
                )

                val packet = DatagramPacket(bytes, bytes.size, addr, targetPort)
                sock.send(packet)

                val connected = lastAckAtMs > 0 && (now - lastAckAtMs) <= 1500L
                _telemetry.update {
                    it.copy(
                        isConnected = connected,
                        packetsSent = seq
                    )
                }
            } catch (_: Exception) {
                // Non-blocking transient failure guard
            }
        }
    }

    fun close() {
        try {
            socket?.close()
            socket = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
