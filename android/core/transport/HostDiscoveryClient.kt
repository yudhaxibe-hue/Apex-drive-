package com.apexdrive.core.transport

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

data class DiscoveredHost(
    val hostId: String,
    val name: String,
    val platform: String, // "windows" | "macos" | "companion"
    val ips: List<String>,
    val bestIp: String,
    val udpPort: Int = 53535,
    val wsPort: Int = 53536,
    val telemetryPort: Int = 53537,
    val httpPort: Int = 5173,
    val appVersion: String = ""
)

/**
 * Cross-platform LAN companion auto-discovery (UDP :53538 + Android NsdManager _apexdrive._udp.)
 * and apexdrive://pair QR URI parser. Never hardcodes Mac or Windows assumptions.
 */
class HostDiscoveryClient(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _hosts = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val hosts: StateFlow<List<DiscoveredHost>> = _hosts.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private var activeScanJob: Job? = null

    fun scanNow(timeoutMs: Long = 2400L, onSingleAutoMatch: ((DiscoveredHost) -> Unit)? = null) {
        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            _isScanning.value = true
            val foundByIp = linkedMapOf<String, DiscoveredHost>()
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val multicastLock = try {
                wifiManager?.createMulticastLock("apexdrive_discovery")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            } catch (_: Exception) {
                null
            }

            val nsdManager = try {
                context.getSystemService(Context.NSD_SERVICE) as? NsdManager
            } catch (_: Exception) {
                null
            }

            val nsdListener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (!service.serviceType.contains("_apexdrive")) return
                    try {
                        @Suppress("DEPRECATION")
                        nsdManager?.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                val ip = info.host?.hostAddress ?: return
                                if (!foundByIp.containsKey(ip)) {
                                    val host = DiscoveredHost(
                                        hostId = ip,
                                        name = info.serviceName.ifBlank { ip },
                                        platform = "companion",
                                        ips = listOf(ip),
                                        bestIp = ip
                                    )
                                    foundByIp[ip] = host
                                    _hosts.value = foundByIp.values.toList()
                                }
                            }
                        })
                    } catch (_: Exception) {
                    }
                }
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }

            try {
                withTimeoutOrNull(timeoutMs + 250L) {
                    try {
                        nsdManager?.discoverServices("_apexdrive._udp.", NsdManager.PROTOCOL_DNS_SD, nsdListener)
                    } catch (_: Exception) {
                    }

                    // Active UDP :53538 broadcast probe (fast on Windows & macOS Wi-Fi)
                    val probeBytes = "APEX_DISCOVER_V1".toByteArray(Charsets.UTF_8)
                    DatagramSocket().use { sock ->
                        sock.broadcast = true
                        sock.soTimeout = 350
                        val targets = linkedSetOf<InetAddress>()
                        try {
                            targets += InetAddress.getByName("255.255.255.255")
                        } catch (_: Exception) {
                        }
                        try {
                            val ifaces = NetworkInterface.getNetworkInterfaces()
                            while (ifaces != null && ifaces.hasMoreElements()) {
                                val iface = ifaces.nextElement()
                                if (!iface.isUp || iface.isLoopback) continue
                                for (ifAddr in iface.interfaceAddresses) {
                                    ifAddr.broadcast?.let { targets += it }
                                }
                            }
                        } catch (_: Exception) {
                        }
                        for (fallback in listOf("192.168.1.255", "192.168.0.255")) {
                            try {
                                targets += InetAddress.getByName(fallback)
                            } catch (_: Exception) {
                            }
                        }
                        for (addr in targets) {
                            try {
                                sock.send(DatagramPacket(probeBytes, probeBytes.size, addr, 53538))
                            } catch (_: Exception) {
                            }
                        }

                        val deadline = System.currentTimeMillis() + timeoutMs
                        val rxBuf = ByteArray(4096)
                        while (System.currentTimeMillis() < deadline && isActive) {
                            try {
                                val pkt = DatagramPacket(rxBuf, rxBuf.size)
                                sock.receive(pkt)
                                val raw = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                                val parsed = parseDiscoveryJson(raw, pkt.address?.hostAddress)
                                if (parsed != null) {
                                    foundByIp[parsed.bestIp] = parsed
                                    _hosts.value = foundByIp.values.toList()
                                }
                            } catch (_: Exception) {
                                // Timeout slice
                            }
                        }
                    }
                }
            } finally {
                try { nsdManager?.stopServiceDiscovery(nsdListener) } catch (_: Exception) {}
                try { if (multicastLock?.isHeld == true) multicastLock.release() } catch (_: Exception) {}
                _isScanning.value = false
            }

            val finalList = foundByIp.values.toList()
            _hosts.value = finalList
            if (finalList.size == 1 && onSingleAutoMatch != null) {
                withContext(Dispatchers.Main) {
                    onSingleAutoMatch(finalList.first())
                }
            }
        }
    }

    suspend fun probeFastestReachableIp(ips: List<String>, telemetryPort: Int = 53537): String? =
        withContext(Dispatchers.IO) {
            for (candidate in ips) {
                val clean = candidate.trim()
                if (clean.isEmpty()) continue
                try {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(clean, telemetryPort), 500)
                        return@withContext clean
                    }
                } catch (_: Exception) {
                }
            }
            ips.firstOrNull { it.isNotBlank() }
        }

    fun close() {
        activeScanJob?.cancel()
        scope.cancel()
    }

    companion object {
        fun parseDiscoveryJson(raw: String, senderIp: String?): DiscoveredHost? {
            return try {
                val obj = JSONObject(raw)
                val magic = obj.optString("magic")
                val type = obj.optString("type")
                if (magic != "APEX_HOST" && type != "apex_host") return null
                val ips = mutableListOf<String>()
                val arr = obj.optJSONArray("ips")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val ip = arr.optString(i).trim()
                        if (ip.isNotEmpty()) ips += ip
                    }
                }
                val flatBest = obj.optString("bestIp", "").trim()
                if (flatBest.isNotEmpty() && flatBest !in ips) ips.add(0, flatBest)
                if (!senderIp.isNullOrBlank() && senderIp !in ips) {
                    ips.add(0, senderIp)
                }
                val bestIp = senderIp?.takeIf { it.isNotBlank() } ?: ips.firstOrNull() ?: return null
                val ports = obj.optJSONObject("ports")
                DiscoveredHost(
                    hostId = obj.optString("hostId", bestIp).ifBlank { bestIp },
                    name = obj.optString("hostName", obj.optString("name", bestIp)).ifBlank { bestIp },
                    platform = obj.optString("platform", obj.optString("os", "companion")).ifBlank { "companion" },
                    ips = ips,
                    bestIp = bestIp,
                    udpPort = ports?.optInt("udp", 53535) ?: obj.optInt("udpPort", 53535),
                    wsPort = ports?.optInt("wsDrive", 53536) ?: obj.optInt("wsPort", 53536),
                    telemetryPort = ports?.optInt("wsTelemetry", 53537) ?: obj.optInt("telemetryPort", 53537),
                    httpPort = ports?.optInt("http", 5173) ?: obj.optInt("httpPort", 5173),
                    appVersion = obj.optString("appVersion", "")
                )
            } catch (_: Exception) {
                null
            }
        }

        fun parsePairUri(rawUri: String): DiscoveredHost? {
            val trimmed = rawUri.trim()
            if (!trimmed.startsWith("apexdrive://pair", ignoreCase = true)) return null
            return try {
                val javaUri = java.net.URI(trimmed)
                val queryMap = mutableMapOf<String, String>()
                val rawQuery = javaUri.rawQuery ?: ""
                if (rawQuery.isNotEmpty()) {
                    for (pair in rawQuery.split('&')) {
                        val idx = pair.indexOf('=')
                        if (idx > 0) {
                            val k = java.net.URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                            val v = java.net.URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                            queryMap[k] = v
                        }
                    }
                }
                val ipsRaw = queryMap["ips"] ?: queryMap["ip"] ?: queryMap["host"] ?: ""
                val ips = ipsRaw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                if (ips.isEmpty()) return null
                val telPort = queryMap["tel"]?.toIntOrNull()?.coerceIn(1024, 65535)
                    ?: queryMap["ws"]?.toIntOrNull()?.takeIf { it == 53537 }
                    ?: 53537
                val wsDrivePort = queryMap["ws"]?.toIntOrNull()?.takeIf { it != 53537 }?.coerceIn(1024, 65535) ?: 53536
                DiscoveredHost(
                    hostId = queryMap["hid"] ?: ips.first(),
                    name = queryMap["name"]?.ifBlank { ips.first() } ?: ips.first(),
                    platform = queryMap["plat"] ?: queryMap["os"] ?: "companion",
                    ips = ips,
                    bestIp = ips.first(),
                    udpPort = queryMap["udp"]?.toIntOrNull()?.coerceIn(1024, 65535) ?: 53535,
                    wsPort = wsDrivePort,
                    telemetryPort = telPort,
                    httpPort = queryMap["http"]?.toIntOrNull()?.coerceIn(1024, 65535) ?: 5173
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
