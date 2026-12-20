package dev.vlad.pvecontrol.data.net

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Sends a Wake-on-LAN magic packet over UDP broadcast.
 *
 * The packet consists of 6 bytes of 0xFF followed by 16 repetitions of the MAC address. It is sent
 * to the specified address, the subnet broadcast address, and 255.255.255.255
 * (at least one route usually works).
 */
object WakeOnLan {

    private val HEX_REGEX = Regex("^[0-9A-Fa-f]{12}$")
    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
    private val DEFAULT_BROADCAST = "255.255.255.255"

    /** Normalizes a MAC address to AA:BB:CC:DD:EE:FF or returns null. */
    fun normalizeMac(raw: String): String? {
        val hex = raw.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        if (!HEX_REGEX.matches(hex)) return null
        return hex.chunked(2).joinToString(":")
    }

    fun isValidBroadcast(raw: String): Boolean {
        val value = raw.trim()
        if (!IPV4_REGEX.matches(value)) return false
        return value.split('.').all { (it.toIntOrNull() ?: return false) in 0..255 }
    }

    fun magicPacket(mac: String): ByteArray {
        val normalized = normalizeMac(mac)
            ?: throw IllegalArgumentException("Некорректный MAC-адрес")
        val macBytes = normalized.split(':').map { it.toInt(16).toByte() }
        val packet = ByteArray(6 + 16 * macBytes.size)
        for (i in 0 until 6) packet[i] = 0xFF.toByte()
        for (repeat in 0 until 16) {
            macBytes.forEachIndexed { index, byte ->
                packet[6 + repeat * macBytes.size + index] = byte
            }
        }
        return packet
    }

    /**
     * Sends the packet three times. Returns the number of successful sends.
     * Throws IOException if no packet could be sent.
     */
    fun send(broadcast: String, port: Int, mac: String): Int {
        val payload = magicPacket(mac)
        val addresses = buildList {
            add(broadcast.trim().ifBlank { DEFAULT_BROADCAST })
            add(DEFAULT_BROADCAST)
            subnetBroadcast(broadcast)?.let(::add)
        }.distinct()

        var sent = 0
        DatagramSocket().use { socket ->
            socket.broadcast = true
            repeat(3) {
                addresses.forEach { address ->
                    runCatching {
                        val packet = DatagramPacket(
                            payload,
                            payload.size,
                            InetAddress.getByName(address),
                            port
                        )
                        socket.send(packet)
                    }.onSuccess { sent++ }
                }
                Thread.sleep(60L)
            }
        }
        if (sent == 0) throw IOException("Не удалось отправить broadcast-пакет")
        return sent
    }

    /** Derives the broadcast address from the server IP (using a /24 mask). */
    fun broadcastForHost(host: String): String? {
        val bare = host.trim()
            .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
            .substringBefore('/')
        val ip = if (bare.count { it == ':' } == 1) bare.substringBefore(':') else bare
        val parts = ip.split('.')
        if (parts.size != 4) return null
        val octets = parts.map { it.toIntOrNull() ?: return null }
        if (octets.any { it !in 0..255 }) return null
        return octets.take(3).joinToString(".") + ".255"
    }

    private fun subnetBroadcast(address: String): String? {
        val value = address.trim()
        if (!isValidBroadcast(value)) return null
        return value.split('.').take(3).joinToString(".") + ".255"
    }
}
