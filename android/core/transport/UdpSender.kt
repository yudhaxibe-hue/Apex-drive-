package com.apexdrive.core.transport

import com.apexdrive.core.model.ControllerState
import com.apexdrive.core.model.SecondaryControlsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicLong

class UdpSender(
    private var targetHost: String = "10.167.84.208", // Mac companion Wi-Fi IP
    private var targetPort: Int = 53535
) {
    private val scope = CoroutineScope(Dispatchers.IO)
    private var socket: DatagramSocket? = null
    private var targetAddress: InetAddress? = null
    private val sequenceCounter = AtomicLong(1L)
    private val sessionId = 0x4150455800010001L // 64-bit session ID

    init {
        reconnect(targetHost, targetPort)
    }

    fun reconnect(host: String, port: Int) {
        targetHost = host
        targetPort = port
        scope.launch {
            try {
                socket?.close()
                socket = DatagramSocket()
                targetAddress = InetAddress.getByName(targetHost)
            } catch (e: Exception) {
                e.printStackTrace()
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
            } catch (e: Exception) {
                // Silently drop on transient network error without blocking UI thread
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
