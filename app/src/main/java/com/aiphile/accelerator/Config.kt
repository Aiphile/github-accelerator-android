package com.aiphile.accelerator

/**
 * 全局配置：域名清单、种子 IP、探测参数，与桌面版 src/config.js 保持同源。
 */
object Config {
    // 缓存与探测参数（同桌面版）
    const val CACHE_TTL_MS = 10 * 60 * 1000L
    const val FAIL_TTL_MS = 30 * 1000L
    const val PROBE_TIMEOUT_MS = 4000
    const val RETRY_ON_FAIL = true
    const val RETRY_TIMEOUT_MS = 8000
    const val MAX_CANDIDATES = 12
    const val BACKEND_CHECK_TIMEOUT_MS = 2500

    /** DNS 应答 TTL（秒）：短一些，设备会定期回来拿最新优选结果 */
    const val DNS_ANSWER_TTL = 30

    /** 一次 DNS 查询最多等多久优选结果；超时先返回上游答案，后台继续算 */
    const val PICK_WAIT_MS = 4200L
    /** 候选收集（上游 DNS + 两个 DoH）的总预算 */
    const val COLLECT_BUDGET_MS = 3200L
    const val DOH_TIMEOUT_MS = 3200
    const val UDP_QUERY_TIMEOUT_MS = 2500

    // VPN 只接管一个虚拟 DNS 地址，其它流量不经过 VPN
    const val VPN_ADDR = "10.111.0.1"
    const val DNS_ADDR = "10.111.0.2"
    const val DNS_PORT = 53
    const val MTU = 1500

    val UPSTREAM_DNS = listOf("223.5.5.5", "119.29.29.29")

    // DoH 源（国内可达，双源互备）
    val DOH_PROVIDERS: List<(String) -> String> = listOf(
        { h -> "https://dns.alidns.com/resolve?name=$h&type=A" },
        { h -> "https://doh.pub/dns-query?name=$h&type=A" }
    )

    // 需要走加速的域名（精确匹配或后缀匹配）
    val PROXY_SUFFIXES = listOf(
        "github.com",
        "githubusercontent.com",
        "githubassets.com",
        "github.io",
        "github.dev",
        "githubapp.com",
        "github.com.cnpmjs.org",
        "ghcr.io",
        "git-lfs.github.com"
    )

    // 证书族共享 IP 池（同 SAN 证书的 GitHub 边缘节点）
    val CERT_FAMILY: Map<String, List<String>> = mapOf(
        "github.com" to listOf("20.205.243.166", "20.247.166.64", "4.237.22.38"),
        "githubusercontent.com" to listOf("185.199.110.133", "185.199.111.133", "185.199.109.133")
    )

    // 通配证书覆盖但后端不同的子域：不允许共享 github.com 的前端 IP
    val CERT_FAMILY_EXCLUDE = listOf(
        "api.github.com",
        "codeload.github.com",
        "gist.github.com",
        "alive.github.com",
        "uploads.github.com",
        "api.github.io"
    )

    // 第 2 类：资料站点（学术文献 + 农业 / 宏观数据）
    val ACADEMIC_SUFFIXES = listOf(
        // 预印本 · 开放获取
        "biorxiv.org",
        "medrxiv.org",
        "doaj.org",
        "core.ac.uk",
        "openalex.org",
        // 出版社 · 期刊平台
        "frontiersin.org",
        "plos.org",
        "tandfonline.com",
        "dl.acm.org",
        "pnas.org",
        "cambridge.org",
        "nejm.org",
        "bmj.com",
        "ascelibrary.org",
        "proquest.com",
        // 元数据接口
        "crossref.org",
        // 农业 / 期货：USDA 报告
        "usda.gov",
        "usda.library.cornell.edu",
        // 宏观 / 大宗商品数据
        "worldbank.org",
        "fao.org",
        "bis.org",
        "indexmundi.com"
    )

    // Cloudflare anycast 同族池：按 SNI 路由，逐个过证书校验
    val CDN_POOL_CF = listOf(
        "104.24.0.1", "104.17.0.1", "104.19.0.1", "104.16.0.1",
        "162.159.0.1", "188.114.97.1", "172.67.0.1", "104.18.0.1"
    )

    val CDN_POOL_FOR = listOf(
        "biorxiv.org", "medrxiv.org", "doaj.org", "core.ac.uk", "openalex.org",
        "frontiersin.org", "plos.org", "tandfonline.com", "dl.acm.org", "pnas.org",
        "cambridge.org", "nejm.org", "bmj.com", "ascelibrary.org", "proquest.com",
        "crossref.org"
    )

    // 后端正确性探针：严格模式只接受 2xx / 405
    val PROBE_PATH: Map<String, String> = mapOf(
        "github.com" to "/",
        "api.github.com" to "/",
        "codeload.github.com" to "/octocat/Hello-World/zip/refs/heads/master"
    )

    // 已知受限域名（仍走候选，但最终由 TLS 握手结果决定）
    val LIMITED_DOMAINS = listOf("raw.githubusercontent.com", "gist.github.com")

    // 种子 IP：DoH 与上游 DNS 都拿不到时的兜底
    val SEED_IPS: Map<String, List<String>> = mapOf(
        "github.com" to listOf("20.205.243.166", "20.247.166.64", "4.237.22.38"),
        "api.github.com" to listOf("20.205.243.168", "140.82.113.6"),
        "codeload.github.com" to listOf("20.247.166.65", "20.205.243.165"),
        "objects.githubusercontent.com" to listOf("185.199.110.133", "185.199.111.133", "185.199.109.133"),
        "gist.githubusercontent.com" to listOf("185.199.110.133", "185.199.111.133"),
        "gist.github.com" to listOf("20.247.166.64", "20.205.243.166"),
        "avatars.githubusercontent.com" to listOf("185.199.110.133", "185.199.111.133"),
        "camo.githubusercontent.com" to listOf("185.199.110.133", "185.199.111.133"),
        "github.githubassets.com" to listOf("185.199.110.133", "185.199.111.133"),
        "www.nass.usda.gov" to listOf("20.140.48.70")
    )

    /** 启动后预热的核心域名 */
    val PREWARM_HOSTS = listOf(
        "github.com",
        "api.github.com",
        "codeload.github.com",
        "objects.githubusercontent.com",
        "github.githubassets.com",
        "avatars.githubusercontent.com"
    )

    fun matches(host: String, list: List<String>): Boolean {
        val h = host.lowercase().trimEnd('.')
        return list.any { h == it || h.endsWith(".$it") }
    }

    fun isTarget(host: String): Boolean = matches(host, PROXY_SUFFIXES) || matches(host, ACADEMIC_SUFFIXES)

    fun isAcademic(host: String): Boolean = matches(host, ACADEMIC_SUFFIXES)

    fun isFamilyExcluded(host: String): Boolean = matches(host, CERT_FAMILY_EXCLUDE)

    fun isCdnPoolHost(host: String): Boolean = matches(host, CDN_POOL_FOR)

    fun familyFor(host: String): List<String>? {
        val h = host.lowercase().trimEnd('.')
        val key = CERT_FAMILY.keys.sortedByDescending { it.length }
            .firstOrNull { h == it || h.endsWith(".$it") } ?: return null
        return CERT_FAMILY[key]
    }
}