package com.wonderstudios.wondershield

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * DNS-only filtering VPN. Only the virtual DNS endpoint is routed into the TUN;
 * ordinary app traffic remains on Android's normal network route.
 */
class VpnDnsService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private val running = AtomicBoolean(false)
    private var worker: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopFiltering()
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        startForeground(NOTIFICATION_ID, notification())
        startFiltering()
        return START_STICKY
    }

    private fun startFiltering() {
        if (running.get()) return
        val fd = Builder().setSession("Wonder Shield").setMtu(1500)
            .addAddress("10.111.222.2", 32)
            .addDnsServer(DNS_GATEWAY)
            .addRoute(DNS_GATEWAY, 32)
            .establish() ?: run {
                isRunning = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
        tun = fd
        running.set(true)
        isRunning = true
        worker = Thread({ packetLoop(fd) }, "WonderShield-DNS").apply { start() }
    }

    private fun packetLoop(fd: ParcelFileDescriptor) {
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val buffer = ByteArray(32767)
        try {
            while (running.get()) {
                val size = input.read(buffer)
                if (size <= 0) continue
                val response = runCatching { processIpv4UdpDns(buffer.copyOf(size)) }.getOrNull()
                if (response != null && running.get()) {
                    output.write(response)
                    output.flush()
                }
            }
        } catch (_: Exception) {
            // TUN closure is expected when Android revokes or replaces the VPN.
        } finally {
            running.set(false)
            isRunning = false
        }
    }

    private fun processIpv4UdpDns(packet: ByteArray): ByteArray? {
        if (packet.size < 28 || ((packet[0].toInt() ushr 4) and 15) != 4) return null
        val ihl = (packet[0].toInt() and 15) * 4
        if (ihl < 20 || packet.size < ihl + 8 || (packet[9].toInt() and 255) != 17) return null
        if (!packet.copyOfRange(16, 20).contentEquals(DNS_GATEWAY_BYTES)) return null
        if (u16(packet, ihl + 2) != 53) return null
        val udpLength = u16(packet, ihl + 4)
        if (udpLength < 20 || packet.size < ihl + udpLength) return null
        val query = packet.copyOfRange(ihl + 8, ihl + udpLength)
        if (query.size !in 12..4096 || (query[2].toInt() and 0x80) != 0) return null
        val host = dnsQueryHost(query)
        if (host.isNotBlank() && DomainPolicy.isAdBlockingEnabled(this) && DomainPolicy.isAdHost(host)) {
            BlockStats.recordAd(this, host)
            return buildResponse(packet, ihl, blockedDnsResponse(query))
        }
        if (host.isNotBlank() && DomainPolicy.isBlocked(host)) {
            BlockStats.recordSite(this, host)
            return buildResponse(packet, ihl, blockedDnsResponse(query))
        }

        // Retry the secondary Family endpoint if the primary resolver is unavailable.
        val answer = try {
            forwardDnsOverTls(query, PRIMARY_DNS)
        } catch (_: Exception) {
            try {
                forwardDnsOverTls(query, SECONDARY_DNS)
            } catch (_: Exception) {
                // Last-resort UDP fallback keeps ordinary browsing working if DoT is blocked.
                try { forwardDnsUdp(query, PRIMARY_DNS) } catch (_: Exception) { servfail(query) }
            }
        }
        if (host.isNotBlank() && (answer[3].toInt() and 0x0F) == 3) {
            // Count resolver-confirmed NXDOMAIN filtering; it may include adult or other unsafe domains.
            BlockStats.recordSite(this, host)
        }
        return buildResponse(packet, ihl, answer)
    }

    private fun dnsQueryHost(query: ByteArray): String {
        return try {
            var offset = 12
            val labels = mutableListOf<String>()
            while (offset < query.size) {
                val length = query[offset++].toInt() and 255
                if (length == 0) break
                if (length > 63 || offset + length > query.size) return ""
                labels.add(String(query, offset, length, Charsets.US_ASCII))
                offset += length
            }
            labels.joinToString(".").lowercase()
        } catch (_: Exception) { "" }
    }

    private fun blockedDnsResponse(query: ByteArray): ByteArray {
        val response = query.copyOf()
        response[2] = ((response[2].toInt() and 1) or 0x80).toByte() // QR, preserve RD
        response[3] = ((response[3].toInt() and 0x70) or 0x80 or 0x03).toByte() // RA + NXDOMAIN
        response[6] = 0; response[7] = 0
        response[8] = 0; response[9] = 0
        response[10] = 0; response[11] = 0
        return response
    }

    private fun forwardDnsUdp(query: ByteArray, address: String): ByteArray {
        val socket = DatagramSocket()
        try {
            check(protect(socket)) { "Could not protect fallback DNS socket from VPN routing" }
            socket.soTimeout = READ_TIMEOUT_MS
            socket.connect(InetSocketAddress(address, 53))
            socket.send(DatagramPacket(query, query.size))
            val data = ByteArray(4096)
            val packet = DatagramPacket(data, data.size)
            socket.receive(packet)
            require(packet.length >= 12) { "Invalid UDP DNS response" }
            return packet.data.copyOf(packet.length)
        } finally {
            socket.close()
        }
    }

    private fun forwardDnsOverTls(query: ByteArray, address: String): ByteArray {
        val raw = Socket()
        check(protect(raw)) { "Could not protect upstream DNS socket from VPN routing" }
        try {
            raw.connect(InetSocketAddress(address, 853), CONNECT_TIMEOUT_MS)
            raw.soTimeout = READ_TIMEOUT_MS
            val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                .createSocket(raw, TLS_HOST, 853, true) as SSLSocket
            try {
                ssl.soTimeout = READ_TIMEOUT_MS
                ssl.sslParameters = ssl.sslParameters.apply {
                    serverNames = listOf(SNIHostName(TLS_HOST))
                    endpointIdentificationAlgorithm = "HTTPS"
                }
                ssl.startHandshake()
                val output = DataOutputStream(ssl.outputStream)
                output.writeShort(query.size)
                output.write(query)
                output.flush()
                val input = DataInputStream(ssl.inputStream)
                val length = input.readUnsignedShort()
                require(length in 12..4096) { "Invalid DNS-over-TLS response length" }
                return ByteArray(length).also { input.readFully(it) }
            } finally {
                ssl.close()
            }
        } finally {
            runCatching { raw.close() }
        }
    }

    /** A valid DNS SERVFAIL response prevents an upstream timeout from silently hanging lookups. */
    private fun servfail(query: ByteArray): ByteArray {
        val response = query.copyOf()
        response[2] = ((response[2].toInt() and 1) or 0x80).toByte() // QR, preserve RD
        response[3] = ((response[3].toInt() and 0x70) or 0x80 or 0x02).toByte() // RA + SERVFAIL
        response[6] = 0; response[7] = 0
        response[8] = 0; response[9] = 0
        response[10] = 0; response[11] = 0
        return response
    }

    private fun buildResponse(request: ByteArray, ihl: Int, dns: ByteArray): ByteArray {
        val udpLength = 8 + dns.size
        val result = ByteArray(ihl + udpLength)
        request.copyInto(result, 0, 0, ihl)
        for (i in 0..3) {
            result[12 + i] = request[16 + i]
            result[16 + i] = request[12 + i]
        }
        put16(result, 2, result.size)
        result[8] = 64.toByte()
        result[10] = 0; result[11] = 0
        val u = ihl
        result[u] = request[u + 2]; result[u + 1] = request[u + 3]
        result[u + 2] = request[u]; result[u + 3] = request[u + 1]
        put16(result, u + 4, udpLength)
        result[u + 6] = 0; result[u + 7] = 0 // IPv4 UDP checksum may be zero.
        dns.copyInto(result, u + 8)
        put16(result, 10, checksum(result, ihl))
        return result
    }

    private fun checksum(data: ByteArray, length: Int): Int {
        var sum = 0L
        var i = 0
        while (i + 1 < length) {
            sum += (((data[i].toInt() and 255) shl 8) or (data[i + 1].toInt() and 255)).toLong()
            i += 2
        }
        while ((sum shr 16) != 0L) sum = (sum and 65535) + (sum shr 16)
        return sum.inv().toInt() and 65535
    }

    private fun u16(a: ByteArray, i: Int) = ((a[i].toInt() and 255) shl 8) or (a[i + 1].toInt() and 255)
    private fun put16(a: ByteArray, i: Int, v: Int) { a[i] = (v ushr 8).toByte(); a[i + 1] = v.toByte() }

    private fun stopFiltering() {
        running.set(false)
        isRunning = false
        runCatching { tun?.close() }
        tun = null
        worker?.interrupt()
        worker = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onRevoke() { stopFiltering(); stopSelf(); super.onRevoke() }
    override fun onDestroy() { stopFiltering(); super.onDestroy() }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Wonder Shield protection", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun notification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        return builder.setContentTitle("Wonder Shield is active")
            .setContentText("DNS content filtering is running")
            .setSmallIcon(android.R.drawable.ic_lock_lock).setOngoing(true).build()
    }

    companion object {
        const val ACTION_START = "com.wonderstudios.wondershield.START"
        const val ACTION_STOP = "com.wonderstudios.wondershield.STOP"
        private const val CHANNEL_ID = "wonder_shield_protection"
        private const val NOTIFICATION_ID = 4107
        private const val DNS_GATEWAY = "10.111.222.1"
        private val DNS_GATEWAY_BYTES = byteArrayOf(10.toByte(), 111.toByte(), 222.toByte(), 1.toByte())
        private const val PRIMARY_DNS = "1.1.1.3"
        private const val SECONDARY_DNS = "1.0.0.3"
        private const val TLS_HOST = "family.cloudflare-dns.com"
        private const val CONNECT_TIMEOUT_MS = 5000
        private const val READ_TIMEOUT_MS = 5000
        @Volatile var isRunning = false
            private set
    }
}
