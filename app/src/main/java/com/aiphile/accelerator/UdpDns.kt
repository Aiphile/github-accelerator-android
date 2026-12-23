package com.aiphile.accelerator

import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket
import java.security.SecureRandom

/** socket 保护回调：让 socket 绕过 VPN（VPN 只路由一个 DNS 地址，保护是双保险） */
class NetProtect(
    val tcp: ((Socket) -> Boolean)? = null,
    val udp: ((DatagramSocket) -> Boolean)? = null
)

/** 极简 UDP DNS 客户端：用于上游转发与候选收集 */
object UdpDns {
    private val rnd = SecureRandom()
    private val IPV4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    fun isIPv4(s: String): Boolean = IPV4.matches(s)

    /** 发送原始 DNS 报文，返回原始应答（失败返回 null） */
    fun exchange(server: String, query: ByteArray, protect: NetProtect?, timeoutMs: Int): ByteArray? {
        var s: DatagramSocket? = null
        return try {
            s = DatagramSocket()
            protect?.udp?.invoke(s)
            s.soTimeout = timeoutMs
            val addr = InetAddress.getByName(server)
            s.send(DatagramPacket(query, query.size, addr, 53))
            val buf = ByteArray(4096)
            val p = DatagramPacket(buf, buf.size)
            s.receive(p)
            buf.copyOf(p.length)
        } catch (_: Exception) {
            null
        } finally {
            try { s?.close() } catch (_: Exception) {}
        }
    }

    /** 向指定服务器查 A 记录 */
    fun queryA(server: String, host: String, protect: NetProtect?, timeoutMs: Int): List<String> {
        val resp = exchange(server, buildQueryA(host), protect, timeoutMs) ?: return emptyList()
        return parseAAnswers(resp)
    }

    fun buildQueryA(host: String): ByteArray {
        val out = ByteArrayOutputStream()
        val id = rnd.nextInt(0xFFFF)
        out.write((id shr 8) and 0xFF)
        out.write(id and 0xFF)
        out.write(0x01); out.write(0x00)         // flags: RD
        out.write(0x00); out.write(0x01)         // QDCOUNT = 1
        repeat(6) { out.write(0) }               // AN/NS/AR = 0
        for (label in host.trimEnd('.').split('.')) {
            val b = label.toByteArray(Charsets.US_ASCII)
            if (b.isEmpty() || b.size > 63) return out.toByteArray()
            out.write(b.size)
            out.write(b)
        }
        out.write(0)
        out.write(0x00); out.write(0x01)         // QTYPE A
        out.write(0x00); out.write(0x01)         // QCLASS IN
        return out.toByteArray()
    }

    /** 解析 DNS 应答中的 A 记录 */
    fun parseAAnswers(resp: ByteArray): List<String> {
        val out = ArrayList<String>()
        if (resp.size < 12) return out
        val qd = u16(resp, 4)
        val an = u16(resp, 6)
        var i = 12
        try {
            repeat(qd) {
                i = skipName(resp, i)
                i += 4
            }
            repeat(an) {
                i = skipName(resp, i)
                if (i + 10 > resp.size) return out
                val type = u16(resp, i)
                val rdLen = u16(resp, i + 8)
                val rdStart = i + 10
                if (type == 1 && rdLen == 4 && rdStart + 4 <= resp.size) {
                    out.add("${resp[rdStart].toInt() and 0xFF}.${resp[rdStart + 1].toInt() and 0xFF}.${resp[rdStart + 2].toInt() and 0xFF}.${resp[rdStart + 3].toInt() and 0xFF}")
                }
                i = rdStart + rdLen
            }
        } catch (_: Exception) {
            // 报文截断：返回已解析部分
        }
        return out.distinct()
    }

    /** 跳过（可能压缩的）域名，返回其后第一个字节的下标 */
    fun skipName(buf: ByteArray, start: Int): Int {
        var i = start
        var guard = 0
        while (i < buf.size && guard++ < 128) {
            val len = buf[i].toInt() and 0xFF
            if (len == 0) return i + 1
            if (len and 0xC0 == 0xC0) return i + 2
            i += 1 + len
        }
        throw IllegalArgumentException("bad dns name")
    }

    fun u16(b: ByteArray, off: Int): Int = ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)
}