package com.aiphile.accelerator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramSocket
import java.net.Socket
import java.util.concurrent.Executors

/**
 * 只接管 DNS 的 VpnService：
 *  - VPN 只路由一个虚拟地址 10.111.0.2/32，所有 DNS 查询（UDP 53）进入本服务；
 *  - 对 GitHub / 学术站域名：用与桌面版相同的「TLS 证书 + 后端校验 + 延迟」规则选出最优 IP，
 *    直接在 DNS 应答里返回这个 IP；设备随后直连该 IP，流量不经过本服务、不经过第三方；
 *  - AAAA 查询返回空应答（强制 IPv4，与桌面版 family:4 一致）；
 *  - 其它域名、优选失败：原样转发给上游 DNS。
 */
class DnsVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.aiphile.accelerator.action.START"
        const val ACTION_STOP = "com.aiphile.accelerator.action.STOP"
        private const val CHANNEL_ID = "accel_status"
        private const val NOTIF_ID = 1001
        private const val TAG = "AccelVpn"
    }

    @Volatile
    private var running = false
    private var tun: ParcelFileDescriptor? = null
    private var readerThread: Thread? = null
    private var out: FileOutputStream? = null
    private val outLock = Any()
    private val workers = Executors.newCachedThreadPool()
    private var resolver: Resolver? = null
    private var protector: NetProtect? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                return START_NOT_STICKY
            }
            else -> {
                startForegroundCompat()
                if (!running) startVpn()
            }
        }
        return START_NOT_STICKY
    }

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "加速状态", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
    }

    private fun startForegroundCompat() {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("网络加速器运行中")
            .setContentText("正在为 GitHub 与学术站优选线路 · 点按打开")
            .setContentIntent(pi)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun startVpn() {
        try {
            val builder = Builder()
                .setSession("网络加速器")
                .setMtu(Config.MTU)
                .addAddress(Config.VPN_ADDR, 30)
                .addDnsServer(Config.DNS_ADDR)
                .addRoute(Config.DNS_ADDR, 32)
                .setBlocking(true)
            if (Build.VERSION.SDK_INT >= 29) builder.setMetered(false)
            val fd = builder.establish()
            if (fd == null) {
                Log.w(TAG, "establish() returned null (no consent?)")
                stopVpn()
                return
            }
            tun = fd
            val p = NetProtect(
                tcp = { s: Socket -> protect(s) },
                udp = { s: DatagramSocket -> protect(s) }
            )
            protector = p
            val r = Resolver(p)
            resolver = r
            Engine.queries.set(0)
            Engine.optimized.set(0)
            Engine.markRunning(r)
            out = FileOutputStream(fd.fileDescriptor)
            val input = FileInputStream(fd.fileDescriptor)
            running = true

            readerThread = Thread {
                val buf = ByteArray(32767)
                while (running) {
                    val n = try {
                        input.read(buf)
                    } catch (_: Exception) {
                        break
                    }
                    if (n <= 0) continue
                    val pkt = buf.copyOf(n)
                    try {
                        workers.execute { handlePacket(pkt) }
                    } catch (_: Exception) {
                        break
                    }
                }
            }.also {
                it.name = "tun-reader"
                it.start()
            }

            workers.execute {
                try { r.warmSeeds() } catch (_: Exception) {}
            }
            Log.i(TAG, "VPN started, DNS optimiser listening on ${Config.DNS_ADDR}:53")
        } catch (e: Exception) {
            Log.e(TAG, "startVpn failed", e)
            stopVpn()
        }
    }

    private fun handlePacket(pkt: ByteArray) {
        val parsed = IpUdp.parseQuery(pkt) ?: return
        if (parsed.dstPort != Config.DNS_PORT) return
        val q = parsed.payload
        if (q.size < 12) return
        Engine.queries.incrementAndGet()

        val question = DnsPacket.parseQuestion(q)
        val respPayload: ByteArray? = if (question != null && Config.isTarget(question.host)) {
            when (question.type) {
                1 -> { // A
                    val entry = resolver?.pick(question.host)
                    if (entry != null && entry.ok && entry.ip != null) {
                        Engine.optimized.incrementAndGet()
                        DnsPacket.buildAResponse(q, question, entry.ip, Config.DNS_ANSWER_TTL)
                    } else {
                        forwardUpstream(q)
                    }
                }
                28 -> DnsPacket.buildEmptyResponse(q, question) // AAAA：强制走 IPv4
                else -> forwardUpstream(q)
            }
        } else {
            forwardUpstream(q)
        }
        if (respPayload == null) return

        val respPkt = IpUdp.build(
            srcIp = parsed.dstIp,
            srcPort = Config.DNS_PORT,
            dstIp = parsed.srcIp,
            dstPort = parsed.srcPort,
            payload = respPayload
        )
        synchronized(outLock) {
            try {
                out?.write(respPkt)
                out?.flush()
            } catch (_: Exception) {
            }
        }
    }

    private fun forwardUpstream(q: ByteArray): ByteArray? {
        val p = protector
        for (srv in Config.UPSTREAM_DNS) {
            val r = UdpDns.exchange(srv, q, p, Config.DNS_ANSWER_TTL * 100)
            if (r != null && r.isNotEmpty()) return r
        }
        return null
    }

    private fun stopVpn() {
        running = false
        try { tun?.close() } catch (_: Exception) {}
        tun = null
        try { out?.close() } catch (_: Exception) {}
        out = null
        readerThread = null
        try { resolver?.close() } catch (_: Exception) {}
        resolver = null
        protector = null
        Engine.markStopped()
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
        stopSelf()
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        running = false
        try { tun?.close() } catch (_: Exception) {}
        tun = null
        try { resolver?.close() } catch (_: Exception) {}
        resolver = null
        Engine.markStopped()
        workers.shutdownNow()
        super.onDestroy()
    }
}