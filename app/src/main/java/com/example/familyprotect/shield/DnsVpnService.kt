package com.example.familyprotect.shield

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.familyprotect.MainActivity
import com.example.familyprotect.R
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.ProtectionPrefs
import com.example.familyprotect.core.Screens
import com.example.familyprotect.core.Services
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.event
import com.example.familyprotect.ui.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local DNS-only VPN service that sinks blocked domains to `0.0.0.0` and forwards all other DNS
 * queries to `8.8.8.8:53` via protected UDP sockets.
 */
class DnsVpnService : VpnService() {
    private val running = AtomicBoolean(false)
    private val writeLock = Any()
    private val deduper = Deduper()

    @Volatile
    private var tunInterface: ParcelFileDescriptor? = null

    @Volatile
    private var tunOut: FileOutputStream? = null

    private var readerThread: Thread? = null
    private var scope: CoroutineScope? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpn()
            stopSelf()
            return START_NOT_STICKY
        }

        ensureForeground()
        startVpnIfNeeded()
        return START_STICKY
    }

    override fun onRevoke() {
        Log.i(TAG, "VPN permission revoked")
        stopVpn()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    private fun startVpnIfNeeded() {
        if (running.get() && tunInterface != null) return

        val tun = runCatching {
            Builder()
                .setSession("FamilyProtect")
                .addAddress(VPN_ADDR, 32)
                .addDnsServer(VPN_DNS)
                .addRoute(VPN_DNS, 32)
                .setBlocking(true)
                .apply {
                    runCatching { addDisallowedApplication(packageName) }
                }
                .establish()
        }.onFailure {
            Log.w(TAG, "Failed to establish VPN: ${it.message}")
        }.getOrNull()

        if (tun == null) {
            Log.w(TAG, "VPN establish returned null; stopping service")
            stopForegroundCompat()
            stopSelf()
            return
        }

        tunInterface = tun
        tunOut = FileOutputStream(tun.fileDescriptor)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        running.set(true)

        readerThread = Thread({ readLoop(tun) }, "FpDnsVpnReader").apply {
            isDaemon = true
            start()
        }
        Log.i(TAG, "DnsVpnService started")
    }

    private fun readLoop(tun: ParcelFileDescriptor) {
        val input = FileInputStream(tun.fileDescriptor)
        val buffer = ByteArray(MAX_PACKET_SIZE)

        while (running.get()) {
            val length = try {
                input.read(buffer)
            } catch (_: Throwable) {
                if (running.get()) {
                    Log.d(TAG, "TUN read ended")
                }
                break
            }

            if (length <= 0) {
                if (!running.get()) break
                continue
            }

            val udp = DnsPacket.parseIpv4Udp(buffer, length) ?: continue
            if (udp.dstPort != DNS_PORT) continue

            val rawName = DnsPacket.questionName(udp.payload)
            val domain = rawName?.let { Domains.normalize(it) }.orEmpty()

            if (shouldBlockDomain(domain, ProtectionPrefs.webBlock.value, Services.blocklist::isBlocked)) {
                handleBlockedDns(udp, domain)
            } else {
                scope?.launch {
                    forwardDns(udp)
                }
            }
        }
    }

    private fun handleBlockedDns(udp: UdpPacket, domain: String) {
        val dnsResp = DnsPacket.blockedResponse(udp.payload)
        if (dnsResp.isNotEmpty()) {
            val ipResp = DnsPacket.buildIpv4Udp(udp.dstIp, udp.srcIp, udp.dstPort, udp.srcPort, dnsResp)
            writeToTun(ipResp)
        }

        if (Domains.matches(domain, DOH_DOMAINS)) return

        if (deduper.shouldReport(domain)) {
            EventBus.report(
                event(
                    type = EventType.LINK_BLOCKED,
                    severity = Severity.WARN,
                    title = "Đã chặn trang lừa đảo $domain",
                    url = domain,
                ),
            )
            postBlockedNotification(domain)
        }
    }

    private fun forwardDns(udp: UdpPacket) {
        try {
            DatagramSocket().use { socket ->
                if (!protect(socket)) {
                    Log.w(TAG, "Failed to protect upstream DNS socket")
                    return
                }
                socket.soTimeout = UPSTREAM_TIMEOUT_MS
                val upstream = InetAddress.getByName(UPSTREAM_DNS)
                socket.send(DatagramPacket(udp.payload, udp.payload.size, upstream, DNS_PORT))

                val respBuf = ByteArray(DNS_RECV_BUF_SIZE)
                val respPacket = DatagramPacket(respBuf, respBuf.size)
                socket.receive(respPacket)

                val payload = respPacket.data.copyOfRange(0, respPacket.length)
                val ipResp = DnsPacket.buildIpv4Udp(udp.dstIp, udp.srcIp, udp.dstPort, udp.srcPort, payload)
                writeToTun(ipResp)
            }
        } catch (t: Throwable) {
            Log.d(TAG, "DNS forward skipped: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun writeToTun(packet: ByteArray) {
        if (packet.isEmpty() || !running.get()) return
        val out = tunOut ?: return
        synchronized(writeLock) {
            try {
                out.write(packet)
            } catch (_: Throwable) {
                // Ignore writes racing with VPN teardown.
            }
        }
    }

    private fun stopVpn() {
        running.set(false)
        scope?.cancel()
        scope = null
        runCatching { tunOut?.close() }
        tunOut = null
        runCatching { tunInterface?.close() }
        tunInterface = null
        readerThread?.interrupt()
        readerThread = null
        stopForegroundCompat()
    }

    private fun ensureForeground() {
        createChannels()
        val notification = buildGuardNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(GUARD_NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(GUARD_NOTIF_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(GUARD_CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        GUARD_CHANNEL_ID,
                        "FamilyProtect",
                        NotificationManager.IMPORTANCE_LOW,
                    ),
                )
            }
            if (manager.getNotificationChannel(ALERT_CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        ALERT_CHANNEL_ID,
                        "Cảnh báo bảo mật",
                        NotificationManager.IMPORTANCE_HIGH,
                    ),
                )
            }
        }
    }

    private fun buildGuardNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, GUARD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fp)
            .setContentTitle("FamilyProtect")
            .setContentText("Đang chặn trang web lừa đảo")
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }

    private fun postBlockedNotification(domain: String) {
        createChannels()
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val args = Bundle().apply { putString("domain", domain) }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(Screens.EXTRA_SCREEN, Screen.Link.name)
            putExtra(Screens.EXTRA_ARGS, args)
        }
        val pi = PendingIntent.getActivity(
            this,
            domain.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fp)
            .setContentTitle("Đã chặn trang lừa đảo")
            .setContentText("Đã chặn truy cập tới $domain")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        val notifId = ALERT_NOTIF_BASE + (domain.hashCode() and 0x7FFF)
        manager.notify(notifId, notification)
    }

    companion object {
        private const val TAG = "FpShield"
        private const val VPN_ADDR = "10.111.222.1"
        private const val VPN_DNS = "10.111.222.2"
        private const val UPSTREAM_DNS = "8.8.8.8"
        private const val DNS_PORT = 53
        private const val UPSTREAM_TIMEOUT_MS = 5_000
        private const val MAX_PACKET_SIZE = 32_767
        private const val DNS_RECV_BUF_SIZE = 4_096

        private const val GUARD_CHANNEL_ID = "guard"
        private const val GUARD_NOTIF_ID = 1002
        private const val ALERT_CHANNEL_ID = "shield_alerts"
        private const val ALERT_NOTIF_BASE = 2000
        private const val ACTION_STOP = "com.example.familyprotect.shield.STOP_VPN"

        private val DOH_DOMAINS = setOf(
            "dns.google",
            "cloudflare-dns.com",
            "one.one.one.one",
            "dns.quad9.net",
            "doh.opendns.com",
            "mozilla.cloudflare-dns.com",
        )

        internal fun shouldBlockDomain(
            domain: String,
            webBlockEnabled: Boolean,
            isBlocked: (String) -> Boolean,
        ): Boolean = webBlockEnabled && domain.isNotEmpty() && isBlocked(domain)

        fun start(ctx: Context) {
            val appCtx = ctx.applicationContext ?: ctx
            if (prepare(appCtx) != null) return
            val intent = Intent(appCtx, DnsVpnService::class.java)
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure {
                Log.w(TAG, "Failed to start DnsVpnService: ${it.message}")
            }
        }

        fun stop(ctx: Context) {
            val appCtx = ctx.applicationContext ?: ctx
            runCatching {
                appCtx.stopService(Intent(appCtx, DnsVpnService::class.java))
            }
        }
    }
}
