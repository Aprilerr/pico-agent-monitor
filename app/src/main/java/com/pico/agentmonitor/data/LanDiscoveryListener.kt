package com.pico.agentmonitor.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

/**
 * Listens for LAN UDP discovery beacons broadcast by the host Agent Monitor Bridge.
 */
class LanDiscoveryListener(
    private val discoveryPort: Int = 7891,
) {
    suspend fun listen(onHostDiscovered: (DiscoveredHost) -> Unit) = withContext(Dispatchers.IO) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 1500
                bind(InetSocketAddress(discoveryPort))
            }
            val buffer = ByteArray(2048)
            while (currentCoroutineContext().isActive) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                    val payload = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val senderIp = packet.address?.hostAddress.orEmpty()
                    val discovered = MonitorJsonParser.parseDiscoveryBeacon(payload, senderIp)
                    if (discovered != null) {
                        onHostDiscovered(discovered)
                    }
                } catch (_: SocketTimeoutException) {
                    // Normal polling timeout to check coroutine cancellation
                } catch (_: Exception) {
                    // Ignore malformed UDP packets on the LAN
                }
            }
        } catch (_: Exception) {
            // UDP discovery is optional; manual LAN address remains available
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }
}
