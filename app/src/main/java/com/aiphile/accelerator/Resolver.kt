package com.aiphile.accelerator

import android.util.Log
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

/**
 * 候选收集 + TLS 握手测速 + 三步校验（证书有效 / 后端正确 / 延迟最低）+ 缓存。
 * 逻辑移植自桌面版 src/resolver.js。
 */
class Resolver(private val protect: NetProtect? = null) {

    data class Entry(val ip: String?, val ms: Int, val at: Long, val ok: Boolean, val reason: String = "OK")

    private data class ProbeResult(val ip: String, val ms: Int, val ok: Boolean, val err: String = "")

    private val cache = ConcurrentHashMap<String, Entry>()
    private val inflight = HashMap<String, Future<Entry>>()
    private val lock = Any()
    private val probePool: ExecutorService = Executors.newFixedThreadPool(24)
    private val resolvePool: ExecutorService = Executors.newCachedThreadPool()
    private val auxPool: ExecutorService = Executors.newCachedThreadPool()

    @Volatile
    private var closed = false

    fun close() {
        closed = true
        probePool.shutdownNow()
        resolvePool.shutdownNow()
        auxPool.shutdownNow()
    }

    fun snapshot(): Map<String, Entry> = HashMap(cache)

    private fun isStale(e: Entry): Boolean {
        val ttl = if (e.ok) Config.CACHE_TTL_MS else Config.FAIL_TTL_MS
        return System.currentTimeMillis() - e.at > ttl
    }

    private fun ensureTask(h: String): Future<Entry> {
        synchronized(lock) {
            inflight[h]?.let { return it }
            val nf = resolvePool.submit(Callable {
                try {
                    resolveHost(h)
                } finally {
                    synchronized(lock) { inflight.remove(h) }
                }
            })
            inflight[h] = nf
            return nf
        }
    }

    /** 带缓存 + 单飞：最多等 waitMs，超时返回 null（后台继续算，结果会写进缓存） */
    fun pick(host: String, waitMs: Long = Config.PICK_WAIT_MS): Entry? {
        val h = host.lowercase().trimEnd('.')
        val cached = cache[h]
        if (cached != null && !isStale(cached)) return cached
        val fut = ensureTask(h)
        return try {
            fut.get(waitMs.coerceAtLeast(0), TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            null
        }
    }

    /** 后台预热，不等结果 */
    fun warm(host: String) {
        if (closed) return
        val h = host.lowercase().trimEnd('.')
        val cached = cache[h]
        if (cached != null && !isStale(cached)) return
        try { ensureTask(h) } catch (_: Exception) {}
    }

    /** 启动后按顺序预热核心域名（单个线程，避免同时打满探测池） */
    fun warmSeeds() {
        for (h in Config.PREWARM_HOSTS) {
            if (closed) return
            try {
                ensureTask(h).get(9000, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
            }
        }
    }

    private fun resolveHost(host: String): Entry {
        if (closed) return Entry(null, -1, System.currentTimeMillis(), false, "CLOSED")
        val candidates = collectCandidates(host)
        if (candidates.isEmpty()) {
            val e = Entry(null, -1, System.currentTimeMillis(), false, "NO_CANDIDATE")
            cache[host] = e
            return e
        }
        var good = runProbes(candidates, host, Config.PROBE_TIMEOUT_MS)
        if (good.isEmpty() && Config.isAcademic(host) && Config.RETRY_ON_FAIL) {
            good = runProbes(candidates, host, Config.RETRY_TIMEOUT_MS)
        }
        val entry = if (good.isNotEmpty()) {
            val best = good[0]
            Entry(best.ip, best.ms, System.currentTimeMillis(), true)
        } else {
            Entry(null, -1, System.currentTimeMillis(), false, "ALL_FAILED")
        }
        cache[host] = entry
        if (entry.ok) {
            Log.i(TAG, "优选 $host -> ${entry.ip} (${entry.ms}ms, ${good.size}/${candidates.size})")
        } else {
            Log.i(TAG, "优选 $host 失败 (${entry.reason})")
        }
        return entry
    }

    private fun runProbes(candidates: List<String>, host: String, timeoutMs: Int): List<ProbeResult> {
        val futures = ArrayList<Future<ProbeResult>>(candidates.size)
        for (ip in candidates) {
            futures.add(probePool.submit(Callable { probe(ip, host, timeoutMs) }))
        }
        val good = ArrayList<ProbeResult>()
        val deadline = System.currentTimeMillis() + timeoutMs + 6000L
        for (f in futures) {
            try {
                val remain = (deadline - System.currentTimeMillis()).coerceAtLeast(50L)
                val r = f.get(remain, TimeUnit.MILLISECONDS)
                if (r.ok) good.add(r)
            } catch (_: Exception) {
                f.cancel(true)
            }
        }
        good.sortBy { it.ms }
        return good
    }

    /** 候选 IP：上游 DNS + 种子 + 双 DoH + 证书族共享池 + Cloudflare 同族池 */
    private fun collectCandidates(host: String): List<String> {
        val found = LinkedHashSet<String>()
        val tasks = ArrayList<Future<List<String>>>()
        tasks.add(auxPool.submit(Callable {
            UdpDns.queryA(Config.UPSTREAM_DNS[0], host, protect, Config.UDP_QUERY_TIMEOUT_MS)
        }))
        for (p in Config.DOH_PROVIDERS) {
            tasks.add(auxPool.submit(Callable { dohQuery(host, p) }))
        }
        val lists = Array(tasks.size) { emptyList<String>() }
        val deadline = System.currentTimeMillis() + Config.COLLECT_BUDGET_MS
        for (i in tasks.indices) {
            val remain = (deadline - System.currentTimeMillis()).coerceAtLeast(1L)
            try {
                lists[i] = tasks[i].get(remain, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
                tasks[i].cancel(true)
            }
        }
        lists[0].forEach { if (UdpDns.isIPv4(it)) found.add(it) }
        Config.SEED_IPS[host]?.forEach { found.add(it) }
        for (i in 1 until lists.size) lists[i].forEach { if (UdpDns.isIPv4(it)) found.add(it) }
        if (!Config.isFamilyExcluded(host)) Config.familyFor(host)?.forEach { found.add(it) }
        if (Config.isCdnPoolHost(host)) Config.CDN_POOL_CF.forEach { found.add(it) }
        return found.take(Config.MAX_CANDIDATES)
    }

    private fun dohQuery(host: String, template: (String) -> String): List<String> {
        var conn: HttpsURLConnection? = null
        return try {
            val url = URL(template(URLEncoder.encode(host, "UTF-8")))
            val c = url.openConnection() as HttpsURLConnection
            conn = c
            c.connectTimeout = Config.DOH_TIMEOUT_MS
            c.readTimeout = Config.DOH_TIMEOUT_MS
            c.setRequestProperty("Accept", "application/dns-json")
            if (c.responseCode != 200) return emptyList()
            val body = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONObject(body).optJSONArray("Answer") ?: return emptyList()
            val out = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optInt("type") == 1) {
                    val d = o.optString("data")
                    if (UdpDns.isIPv4(d)) out.add(d)
                }
            }
            out.distinct()
        } catch (_: Exception) {
            emptyList()
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    /** TLS 握手测速 + 证书校验 + 后端正确性校验 */
    private fun probe(ip: String, host: String, timeoutMs: Int): ProbeResult {
        val t0 = System.nanoTime()
        var raw: Socket? = null
        var ssl: SSLSocket? = null
        return try {
            raw = Socket()
            protect?.tcp?.invoke(raw)
            raw.connect(InetSocketAddress(ip, 443), timeoutMs)
            raw.soTimeout = timeoutMs
            val factory = SSLContext.getDefault().socketFactory
            ssl = factory.createSocket(raw, host, 443, true) as SSLSocket
            val params = ssl.sslParameters
            params.endpointIdentificationAlgorithm = "HTTPS"
            ssl.sslParameters = params
            ssl.soTimeout = timeoutMs
            ssl.startHandshake()
            val ms = ((System.nanoTime() - t0) / 1_000_000L).toInt()
            val backendOk = backendCheck(ssl, host)
            try { ssl.close() } catch (_: Exception) {}
            if (backendOk) ProbeResult(ip, ms, true) else ProbeResult(ip, -1, false, "WRONG_BACKEND")
        } catch (e: Exception) {
            try { ssl?.close() } catch (_: Exception) {}
            try { raw?.close() } catch (_: Exception) {}
            ProbeResult(ip, -1, false, e.javaClass.simpleName)
        }
    }

    private fun backendCheck(ssl: SSLSocket, host: String): Boolean {
        return try {
            val path = Config.PROBE_PATH[host]
            val strict = path != null
            val req = "HEAD ${path ?: "/"} HTTP/1.1\r\nHost: $host\r\n" +
                "User-Agent: Mozilla/5.0 (compatible; AcceleratorProbe/1.0)\r\n" +
                "Accept: */*\r\nConnection: close\r\n\r\n"
            ssl.soTimeout = Config.BACKEND_CHECK_TIMEOUT_MS
            val out = ssl.outputStream
            out.write(req.toByteArray(Charsets.ISO_8859_1))
            out.flush()
            val inp = ssl.inputStream
            val sb = StringBuilder()
            var b = inp.read()
            while (b >= 0 && b != '\n'.code && sb.length < 160) {
                sb.append(b.toChar())
                b = inp.read()
            }
            val line = sb.toString().trim()
            val code = line.split(" ").getOrNull(1)?.toIntOrNull() ?: 0
            when {
                code == 0 -> true
                strict -> code in 200..299 || code == 405
                else -> code != 400 && code != 421
            }
        } catch (_: java.net.SocketTimeoutException) {
            true
        } catch (_: Exception) {
            true
        }
    }

    companion object {
        private const val TAG = "AccelResolver"
    }
}