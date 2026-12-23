package com.aiphile.accelerator

import java.util.concurrent.atomic.AtomicInteger

/** 构造 / 解析 IPv4 + UDP 报文（VPN 只承载 UDP 53 的 DNS 流量） */
object IpUdp {
    class Parsed(
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val payload: ByteArray
    )

    private val ipId = AtomicInteger(0x1200)

    fun parseQuery(pkt: ByteArray): Parsed? {
        if (pkt.size < 28) return null
        val vihl = pkt[0].toInt() and 0xFF
        if ((vihl shr 4) != 4) return null
        val ihl = (vihl and 0x0F) * 4
        if (ihl < 20 || pkt.size < ihl + 8) return null
        val totalLen = getU16(pkt, 2)
        val proto = pkt[9].toInt() and 0xFF
        if (proto != 17) return null
        val frag = getU16(pkt, 6) and 0x1FFF
        if (frag != 0) return null
        val dstIp = pkt.copyOfRange(16, 20)
        val srcIp = pkt.copyOfRange(12, 16)
        val srcPort = getU16(pkt, ihl)
        val dstPort = getU16(pkt, ihl + 2)
        val udpLen = getU16(pkt, ihl + 4)
        val dataStart = ihl + 8
        val frameEnd = if (totalLen in (dataStart)..pkt.size) totalLen else pkt.size
        val payloadLen = (udpLen - 8).coerceAtLeast(0)
        val end = minOf(frameEnd, dataStart + payloadLen)
        if (end <= dataStart) return null
        return Parsed(srcIp, dstIp, srcPort, dstPort, pkt.copyOfRange(dataStart, end))
    }

    fun build(srcIp: ByteArray, srcPort: Int, dstIp: ByteArray, dstPort: Int, payload: ByteArray): ByteArray {
        val udpLen = 8 + payload.size
        val total = 20 + udpLen
        val b = ByteArray(total)
        b[0] = 0x45
        b[1] = 0
        putU16(b, 2, total)
        putU16(b, 4, ipId.incrementAndGet() and 0xFFFF)
        putU16(b, 6, 0x4000)             // DF
        b[8] = 64
        b[9] = 17
        // 校验和 @10 先留 0
        System.arraycopy(srcIp, 0, b, 12, 4)
        System.arraycopy(dstIp, 0, b, 16, 4)
        putU16(b, 10, onesComplement(b, 0, 20, 0L))

        putU16(b, 20, srcPort)
        putU16(b, 22, dstPort)
        putU16(b, 24, udpLen)
        putU16(b, 26, 0)
        System.arraycopy(payload, 0, b, 28, payload.size)

        // UDP 校验（含 IPv4 伪首部）
        var sum = 0L
        sum += getU16(b, 12); sum += getU16(b, 14)
        sum += getU16(b, 16); sum += getU16(b, 18)
        sum += 17
        sum += udpLen
        var udpSum = onesComplement(b, 20, udpLen, sum)
        if (udpSum == 0) udpSum = 0xFFFF
        putU16(b, 26, udpSum)
        return b
    }

    private fun onesComplement(b: ByteArray, off: Int, len: Int, initial: Long): Int {
        var sum = initial
        var i = off
        val end = off + len
        while (i + 1 < end) {
            sum += getU16(b, i)
            i += 2
        }
        if (i < end) sum += ((b[i].toInt() and 0xFF) shl 8)
        while ((sum shr 16) != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }

    fun getU16(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    private fun putU16(b: ByteArray, off: Int, v: Int) {
        b[off] = ((v shr 8) and 0xFF).toByte()
        b[off + 1] = (v and 0xFF).toByte()
    }
}