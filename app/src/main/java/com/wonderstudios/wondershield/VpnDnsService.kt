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
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** DNS-only VPN. Only 10.111.222.1/32 is routed into this TUN; other traffic is untouched. */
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
            .addDnsServer("10.111.222.1")
            .addRoute("10.111.222.1", 32)
            .establish() ?: run { stopSelf(); return }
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
                val response = processIpv4UdpDns(buffer.copyOf(size))
                if (response != null && running.get()) {
                    output.write(response)
                    output.flush()
                }
            }
        } catch (_: Exception) {
            // Android can close the TUN on VPN revocation or network teardown.
        } finally {
            running.set(false)
            isRunning = false
        }
    }

    private fun processIpv4UdpDns(packet: ByteArray): ByteArray? {
        if (packet.size < 28 || (packet[0].toInt() ushr 4 and 15) != 4) return null
        val ihl = (packet[0].toInt() and 15) * 4
        if (ihl < 20 || packet.size < ihl + 8 || (packet[9].toInt() and 255) != 17) return null
        if (!packet.copyOfRange(16, 20).contentEquals(byteArrayOf(10.toByte(), 111.toByte(), 222.toByte(), 1.toByte()))) return null
        if (u16(packet, ihl + 2) != 53) return null
        val udpLength = u16(packet, ihl + 4)
        if (udpLength < 20 || packet.size < ihl + udpLength) return null
        val query = packet.copyOfRange(ihl + 8, ihl + udpLength)
        if (query.size < 12) return null
        val answer = forwardDnsOverTls(query)
        return buildResponse(packet, ihl, answer)
    }

    private fun forwardDnsOverTls(query: ByteArray): ByteArray {
        val raw = Socket()
        check(protect(raw)) { "Could not protect upstream DNS socket" }
        raw.connect(InetSocketAddress("1.1.1.3", 853), 6000)
        raw.soTimeout = 6000
        val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory)
            .createSocket(raw, "family.cloudflare-dns.com", 853, true) as SSLSocket
        ssl.soTimeout = 6000
        val parameters = ssl.sslParameters
        parameters.serverNames = listOf(SNIHostName("family.cloudflare-dns.com"))
        parameters.endpointIdentificationAlgorithm = "HTTPS"
        ssl.sslParameters = parameters
        ssl.startHandshake()
        try {
            val output = DataOutputStream(ssl.outputStream)
            output.writeShort(query.size)
            output.write(query)
            output.flush()
            val input = DataInputStream(ssl.inputStream)
            val length = input.readUnsignedShort()
            require(length in 12..4096)
            return ByteArray(length).also { input.readFully(it) }
        } finally {
            ssl.close()
        }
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
        result[10] = 0
        result[11] = 0
        val u = ihl
        result[u] = request[u + 2]
        result[u + 1] = request[u + 3]
        result[u + 2] = request[u]
        result[u + 3] = request[u + 1]
        put16(result, u + 4, udpLength)
        result[u + 6] = 0.toByte()
        result[u + 7] = 0.toByte()
        dns.copyInto(result, u + 8)
        put16(result, 10, checksum(result, ihl))
        return result
    }

    private fun checksum(data: ByteArray, length: Int): Int {
        var sum = 0L
        var i = 0
        while (i < length) {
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
            .setContentText("Encrypted adult-content DNS filtering is running")
            .setSmallIcon(android.R.drawable.ic_lock_lock).setOngoing(true).build()
    }

    companion object {
        const val ACTION_START = "com.wonderstudios.wondershield.START"
        const val ACTION_STOP = "com.wonderstudios.wondershield.STOP"
        private const val CHANNEL_ID = "wonder_shield_protection"
        private const val NOTIFICATION_ID = 4107
        @Volatile var isRunning = false
            private set
    }
}
