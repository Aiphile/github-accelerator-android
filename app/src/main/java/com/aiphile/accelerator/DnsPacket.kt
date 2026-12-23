package com.aiphile.accelerator

import java.io.ByteArrayOutputStream

/** DNS 报文解析与构造（只覆盖 A 查询需要的部分） */
object DnsPacket {
    class Question(val host: String, val type: Int, val qEnd: Int)

    /** 解析单问题 DNS 查询；不是单问题 / 压缩问题名 / 报文异常时返回 null */
    fun parseQuestion(q: ByteArray): Question? {
        if (q.size < 12) return null
        if ((q[2].toInt() and 0x80) != 0) return null   // 这是应答报文，不处理
        val qd = ((q[4].toInt() and 0xFF) shl 8) or (q[5].toInt() and 0xFF)
        if (qd != 1) return null
        var i = 12
        val sb = StringBuilder()
        while (i < q.size) {
            val len = q[i].toInt() and 0xFF
            if (len == 0) { i++; break }
            if (len and 0xC0 != 0) return null
            if (i + 1 + len > q.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(q, i + 1, len, Charsets.US_ASCII))
            i += 1 + len
        }
        if (i + 4 > q.size) return null
        val type = ((q[i].toInt() and 0xFF) shl 8) or (q[i + 1].toInt() and 0xFF)
        return Question(sb.toString().lowercase(), type, i + 4)
    }

    private fun writeHeader(out: ByteArrayOutputStream, query: ByteArray, anCount: Int) {
        out.write(query[0].toInt() and 0xFF)
        out.write(query[1].toInt() and 0xFF)
        out.write(0x80 or (query[2].toInt() and 0x01))   // QR=1, RD 沿用请求
        out.write(0x80)                                   // RA=1, RCODE=0
        out.write(0x00); out.write(0x01)                  // QDCOUNT
        out.write((anCount shr 8) and 0xFF); out.write(anCount and 0xFF)
        repeat(4) { out.write(0) }
    }

    fun buildAResponse(query: ByteArray, q: Question, ip: String, ttl: Int): ByteArray {
        val out = ByteArrayOutputStream()
        writeHeader(out, query, 1)
        out.write(query, 12, q.qEnd - 12)
        out.write(0xC0); out.write(0x0C)                  // NAME 指向问题区偏移 12
        out.write(0x00); out.write(0x01)                  // TYPE A
        out.write(0x00); out.write(0x01)                  // CLASS IN
        out.write((ttl shr 24) and 0xFF)
        out.write((ttl shr 16) and 0xFF)
        out.write((ttl shr 8) and 0xFF)
        out.write(ttl and 0xFF)
        out.write(0x00); out.write(0x04)                  // RDLENGTH
        val parts = ip.split(".")
        if (parts.size == 4) {
            for (p in parts) out.write((p.toIntOrNull() ?: 0) and 0xFF)
        } else {
            repeat(4) { out.write(0) }
        }
        return out.toByteArray()
    }

    /** 空的 NOERROR 应答（用于 AAAA：强制走 IPv4，与桌面版 family:4 一致） */
    fun buildEmptyResponse(query: ByteArray, q: Question): ByteArray {
        val out = ByteArrayOutputStream()
        writeHeader(out, query, 0)
        out.write(query, 12, q.qEnd - 12)
        return out.toByteArray()
    }
}