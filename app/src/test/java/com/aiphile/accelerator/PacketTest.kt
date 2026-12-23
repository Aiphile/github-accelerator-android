package com.aiphile.accelerator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 纯 JVM 测试：DNS 报文解析/构造、IPv4+UDP 封装与校验、域名匹配。 */
class PacketTest {

    @Test
    fun parseQuestion_readsHostAndType() {
        val q = UdpDns.buildQueryA("api.github.com")
        val parsed = DnsPacket.parseQuestion(q)
        assertNotNull(parsed)
        assertEquals("api.github.com", parsed!!.host)
        assertEquals(1, parsed.type)
        assertEquals(q.size, parsed.qEnd)
    }

    @Test
    fun buildAResponse_canBeParsedBack() {
        val q = UdpDns.buildQueryA("github.com")
        val question = DnsPacket.parseQuestion(q)!!
        val resp = DnsPacket.buildAResponse(q, question, "20.247.166.64", 30)

        // QR=1, RD 保留, RA=1, QD=1, AN=1
        assertTrue((resp[2].toInt() and 0x80) != 0)
        assertEquals(0x81, resp[2].toInt() and 0xFF)
        assertEquals(0x80, resp[3].toInt() and 0xFF)
        assertEquals(1, UdpDns.u16(resp, 4))
        assertEquals(1, UdpDns.u16(resp, 6))
        assertEquals(listOf("20.247.166.64"), UdpDns.parseAAnswers(resp))
        // 应答报文不再被当成查询
        assertNull(DnsPacket.parseQuestion(resp))
    }

    @Test
    fun buildEmptyResponse_hasNoAnswers() {
        val q = UdpDns.buildQueryA("github.com")
        // 构造一个 AAAA 查询：改 QTYPE=28
        val aaaa = q.copyOf()
        val qEnd = DnsPacket.parseQuestion(q)!!.qEnd
        aaaa[qEnd - 4] = 0
        aaaa[qEnd - 3] = 28
        val question = DnsPacket.parseQuestion(aaaa)!!
        assertEquals(28, question.type)
        val resp = DnsPacket.buildEmptyResponse(aaaa, question)
        assertEquals(0, UdpDns.u16(resp, 6))
        assertEquals(0x80, resp[3].toInt() and 0xFF)
    }

    @Test
    fun ipUdp_roundTrip_andChecksums() {
        val q = UdpDns.buildQueryA("github.com")
        val src = byteArrayOf(10, 111, 0, 1)
        val dst = byteArrayOf(10, 111, 0, 2)
        val pkt = IpUdp.build(src, 53123, dst, 53, q)

        val parsed = IpUdp.parseQuery(pkt)
        assertNotNull(parsed)
        assertEquals(53123, parsed!!.srcPort)
        assertEquals(53, parsed.dstPort)
        assertTrue(src.contentEquals(parsed.srcIp))
        assertTrue(dst.contentEquals(parsed.dstIp))
        assertTrue(q.contentEquals(parsed.payload))

        // IP 首部校验：16 位反码和应为 0xFFFF
        assertTrue(checksumIsValid(pkt, 0, 20))
        // UDP 校验：伪首部 + UDP 段反码和应为 0xFFFF
        var sum = 0L
        sum += UdpDns.u16(pkt, 12); sum += UdpDns.u16(pkt, 14)
        sum += UdpDns.u16(pkt, 16); sum += UdpDns.u16(pkt, 18)
        sum += 17
        sum += UdpDns.u16(pkt, 24)
        assertTrue(checksumWithInitial(pkt, 20, UdpDns.u16(pkt, 24), sum))
    }

    @Test
    fun ipUdp_responseSwapsAddressesAndPorts() {
        val q = UdpDns.buildQueryA("github.com")
        val pkt = IpUdp.build(byteArrayOf(10, 111, 0, 1), 40000, byteArrayOf(10, 111, 0, 2), 53, q)
        val parsed = IpUdp.parseQuery(pkt)!!
        val question = DnsPacket.parseQuestion(parsed.payload)!!
        val dnsResp = DnsPacket.buildAResponse(parsed.payload, question, "20.205.243.166", 30)
        val respPkt = IpUdp.build(parsed.dstIp, 53, parsed.srcIp, parsed.srcPort, dnsResp)
        val reparsed = IpUdp.parseQuery(respPkt)!!
        assertEquals(53, reparsed.srcPort)
        assertEquals(40000, reparsed.dstPort)
        assertEquals(listOf("20.205.243.166"), UdpDns.parseAAnswers(reparsed.payload))
    }

    @Test
    fun config_domainMatching() {
        assertTrue(Config.isTarget("github.com"))
        assertTrue(Config.isTarget("api.github.com"))
        assertTrue(Config.isTarget("www.nass.usda.gov"))
        assertTrue(Config.isTarget("data.worldbank.org"))
        assertFalse(Config.isTarget("www.google.com"))
        assertFalse(Config.isTarget("example.com"))
        assertTrue(Config.isAcademic("www.nass.usda.gov"))
        assertFalse(Config.isAcademic("github.com"))
        assertTrue(Config.isFamilyExcluded("api.github.com"))
        assertFalse(Config.isFamilyExcluded("github.com"))
        assertTrue(Config.isCdnPoolHost("www.biorxiv.org"))
        assertFalse(Config.isCdnPoolHost("www.nass.usda.gov"))
        // 证书族继承与例外
        assertEquals(3, Config.familyFor("github.com")?.size)
        assertEquals(3, Config.familyFor("github.com")?.size)
        assertEquals(3, Config.familyFor("codeload.github.com")?.size) // 调用方需再查 isFamilyExcluded
        assertNull(Config.familyFor("example.com"))
    }

    @Test
    fun parseAAnswers_handlesCompressedNamesAndMultipleRecords() {
        val q = UdpDns.buildQueryA("github.com")
        val question = DnsPacket.parseQuestion(q)!!
        val one = DnsPacket.buildAResponse(q, question, "20.205.243.166", 30)
        // 手工把 ANCOUNT 改成 2，并追加一条 A 记录（指向同一问题名）
        val extra = byteArrayOf(
            0xC0.toByte(), 0x0C,
            0x00, 0x01, 0x00, 0x01,
            0x00, 0x00, 0x00, 0x1E,
            0x00, 0x04,
            4, 237.toByte(), 22, 38
        )
        val merged = one.copyOf(one.size + extra.size)
        System.arraycopy(extra, 0, merged, one.size, extra.size)
        merged[6] = 0
        merged[7] = 2
        assertEquals(listOf("20.205.243.166", "4.237.22.38"), UdpDns.parseAAnswers(merged))
    }

    private fun checksumIsValid(b: ByteArray, off: Int, len: Int): Boolean = checksumWithInitial(b, off, len, 0L)

    private fun checksumWithInitial(b: ByteArray, off: Int, len: Int, initial: Long): Boolean {
        var sum = initial
        var i = off
        val end = off + len
        while (i + 1 < end) {
            sum += UdpDns.u16(b, i)
            i += 2
        }
        if (i < end) sum += ((b[i].toInt() and 0xFF) shl 8)
        while ((sum shr 16) != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum and 0xFFFF) == 0xFFFFL
    }
}