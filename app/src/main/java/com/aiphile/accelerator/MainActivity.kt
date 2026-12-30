package com.aiphile.accelerator

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class MainActivity : Activity() {

    // ---------- 主题色（原版 / 仿终末地风格 两套，切换即换肤） ----------
    private var ef = false
    private var cBg = 0
    private var cInk = 0
    private var cSub = 0
    private var cLine = 0
    private var cBlue = 0
    private var cBlueSoft = 0
    private var cGreen = 0
    private var cAmber = 0
    private var cRed = 0
    private var cYellow = 0

    private fun applyTheme() {
        if (ef) {
            // 仿终末地风格：纸白 #F4F4F2 / 墨黑 #161616 / 信号黄 #FFFA00
            cBg = Color.parseColor("#F4F4F2")
            cInk = Color.parseColor("#161616")
            cSub = Color.parseColor("#5E5E5E")
            cLine = Color.parseColor("#161616")
            cBlue = Color.parseColor("#161616")
            cBlueSoft = Color.parseColor("#FFFA00")
            cGreen = Color.parseColor("#15803D")
            cAmber = Color.parseColor("#B45309")
            cRed = Color.parseColor("#C81E1E")
            cYellow = Color.parseColor("#FFFA00")
        } else {
            // 原版：浅蓝白
            cBg = Color.parseColor("#F4F7FD")
            cInk = Color.parseColor("#0B1220")
            cSub = Color.parseColor("#64748B")
            cLine = Color.parseColor("#E2E8F5")
            cBlue = Color.parseColor("#2563EB")
            cBlueSoft = Color.parseColor("#EAF1FF")
            cGreen = Color.parseColor("#10B981")
            cAmber = Color.parseColor("#F59E0B")
            cRed = Color.parseColor("#EF4444")
            cYellow = cBlue
        }
    }

    private lateinit var dotStatus: View
    private lateinit var tvStatus: TextView
    private lateinit var tvStatusDesc: TextView
    private lateinit var btnToggle: TextView
    private lateinit var tvCheck: TextView
    private lateinit var tvStatDomains: TextView
    private lateinit var tvStatAvg: TextView
    private lateinit var tvStatQueries: TextView
    private lateinit var tvNodes: TextView
    private var rootScroll: ScrollView? = null

    // 自检结果单独保存，换肤重建界面时不丢
    private var checkMsg: String = "打开时自动检测一次 GitHub 连通性"
    private var checkTone: Int = 0 // 0 默认 / 1 绿 / 2 琥珀 / 3 红 / 4 检测中
    private fun toneColor(tone: Int): Int = when (tone) {
        1 -> cGreen
        2 -> cAmber
        3 -> cRed
        4 -> cSub
        else -> cSub
    }

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refreshUi()
            handler.postDelayed(this, 800)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("accel_prefs", Context.MODE_PRIVATE)
        ef = prefs.getString("skin", "classic") == "ef"
        applyTheme()
        buildUi()
        runSelfCheck()

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2002)
        }

        if (!prefs.getBoolean("guide_seen", false)) {
            prefs.edit().putBoolean("guide_seen", true).apply()
            handler.postDelayed({
                if (!isFinishing && !isDestroyed) showGuide()
            }, 600)
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun label(text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            setLineSpacing(dp(2).toFloat(), 1.25f)
        }

    /** 圆角矩形底：原版圆角 14/20dp，仿终末地风格直角 2dp + 墨线描边 */
    private fun boxBg(color: Int, stroke: Int?, strokeDp: Int = 1, radiusDp: Int = 2): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            if (stroke != null) setStroke(dp(strokeDp), stroke)
        }

    /** 卡片底：仿终末地风格为白底墨线 2dp 直角 + 右下 4dp 墨色硬阴影 */
    private fun cardBg(): Drawable {
        if (!ef) return boxBg(Color.WHITE, cLine, 1, 20)
        val shadow = boxBg(cInk, null, 0, 2)
        val fg = boxBg(Color.WHITE, cInk, 2, 2)
        return LayerDrawable(arrayOf(shadow, fg)).apply {
            setLayerInset(1, 0, 0, dp(4), dp(4))
        }
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        if (ef) setPadding(dp(18), dp(16), dp(18) + dp(4), dp(16) + dp(4))
        else setPadding(dp(18), dp(16), dp(18), dp(16))
        background = cardBg()
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) }
    }

    private fun pill(
        text: String, sizeSp: Float, bg: Int, fg: Int,
        stroke: Int? = null, padV: Int = 12, padH: Int = 18
    ): TextView = TextView(this).apply {
        this.text = text
        setTextColor(fg)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
        background = boxBg(bg, stroke, if (ef) 2 else 1, if (ef) 2 else 14)
        isClickable = true
        isFocusable = true
    }

    private fun marginTop(v: View, topDp: Int): View {
        val lp = (v.layoutParams as? LinearLayout.LayoutParams) ?: LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(topDp)
        v.layoutParams = lp
        return v
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cBg)
            setPadding(dp(18), dp(12), dp(18), dp(28))
        }

        // ---------- 顶栏 ----------
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        val icon = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        }
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(10) }
        }
        titles.addView(label("网络加速器", if (ef) 19f else 20f, cInk, true))
        titles.addView(label("Android v1.1.2 · DNS 优选", 12f, cSub))
        // 风格切换：原版 ⇄ 仿终末地风格
        val styleBtn = pill(
            if (ef) "◐ 仿终末地" else "◐ 原版", 12f,
            if (ef) cYellow else Color.WHITE, cBlue,
            if (ef) cInk else cLine, padV = 8, padH = 10
        ).apply {
            setOnClickListener { toggleSkin() }
        }
        val guideBtn = pill("? 引导", 12f, Color.WHITE, cBlue, if (ef) cInk else cLine, padV = 8, padH = 10).apply {
            setOnClickListener { showGuide() }
        }
        header.addView(icon)
        header.addView(titles)
        header.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        header.addView(styleBtn)
        header.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        header.addView(guideBtn)
        root.addView(header)

        // ---------- 状态卡 ----------
        val statusCard = card()
        val statusRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        dotStatus = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(8) }
            background = dotBg(Color.parseColor("#94A3B8"))
        }
        tvStatus = label("未开启", 16f, cInk, true)
        statusRow.addView(dotStatus)
        statusRow.addView(tvStatus)
        statusCard.addView(statusRow)

        tvStatusDesc = label("", 13f, cSub)
        statusCard.addView(marginTop(tvStatusDesc, 8))

        btnToggle = pill(
            "开启加速", 16f,
            if (ef) cYellow else cBlue, if (ef) cInk else Color.WHITE,
            if (ef) cInk else null, padV = 14
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
            setOnClickListener { onToggle() }
        }
        statusCard.addView(btnToggle)
        root.addView(statusCard)

        // ---------- 启动自检 ----------
        val checkCard = card()
        val checkHead = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        checkHead.addView(label("启动自检", 14f, cInk, true))
        checkHead.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        val recheck = TextView(this).apply {
            text = "重新检测"
            setTextColor(cBlue)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener { runSelfCheck() }
        }
        checkHead.addView(recheck)
        checkCard.addView(checkHead)
        tvCheck = label(checkMsg, 13f, toneColor(checkTone))
        checkCard.addView(marginTop(tvCheck, 4))
        root.addView(checkCard)

        // ---------- 指标三格 ----------
        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        tvStatDomains = addStat(statsRow, "已优选域名", false)
        tvStatAvg = addStat(statsRow, "平均延迟", true)
        tvStatQueries = addStat(statsRow, "DNS 查询", false)
        root.addView(statsRow)

        // ---------- 节点列表 ----------
        val nodesCard = card()
        nodesCard.addView(label("当前优选节点", 14f, cInk, true))
        tvNodes = label("开启后访问 GitHub 或学术站时自动测速选路", 12.5f, cSub)
        nodesCard.addView(marginTop(tvNodes, 8))
        root.addView(nodesCard)

        // ---------- 覆盖范围 ----------
        val scopeCard = card()
        scopeCard.addView(label("覆盖范围", 14f, cInk, true))
        scopeCard.addView(marginTop(label("GitHub 全站 · 16 个学术文献站 · USDA 报告站", 13f, cInk), 8))
        scopeCard.addView(marginTop(label(
            "只选 IP：在本机直连官方服务器，证书由系统校验，不解密流量、不经过第三方。「开启加速」只接管域名解析（VPN 仅路由一个虚拟 DNS 地址），关闭即恢复；手机同一时间只能启用一个 VPN。",
            12.5f, cSub
        ), 6))
        root.addView(scopeCard)

        root.addView(label("免 root · 不装证书 · 无统计上报 · 开源可审计", 11.5f, cSub).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        })

        val uninstallBtn = TextView(this).apply {
            text = "完全卸载 GitHub 加速器"
            setTextColor(cRed)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = boxBg(Color.TRANSPARENT, cRed, 1, if (ef) 2 else 12)
            setOnClickListener { confirmUninstall() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        root.addView(uninstallBtn)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            setBackgroundColor(cBg)
            addView(root)
        }
        rootScroll = scroll
        setContentView(scroll)
    }

    private fun dotBg(color: Int): GradientDrawable = GradientDrawable().apply {
        if (ef) { shape = GradientDrawable.RECTANGLE; cornerRadius = dp(1).toFloat() }
        else shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun addStat(parent: LinearLayout, title: String, rightGap: Boolean): TextView {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = boxBg(Color.WHITE, if (ef) cInk else cLine, 1, if (ef) 2 else 16)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = if (rightGap) dp(8) else dp(8)
            }
        }
        val value = label("—", 18f, cInk, true)
        box.addView(value)
        box.addView(label(title, 11f, cSub))
        parent.addView(box)
        return value
    }

    // ---------- 界面风格切换 ----------
    private fun toggleSkin() {
        ef = !ef
        getSharedPreferences("accel_prefs", Context.MODE_PRIVATE).edit()
            .putString("skin", if (ef) "ef" else "classic").apply()
        applyTheme()
        val y = rootScroll?.scrollY ?: 0
        buildUi()
        rootScroll?.post { rootScroll?.scrollTo(0, y) }
        refreshUi()
        Toast.makeText(this, if (ef) "已切换：仿终末地风格" else "已切换：原版风格", Toast.LENGTH_SHORT).show()
    }

    // ---------- 自检 ----------
    private fun runSelfCheck() {
        checkMsg = "检测中…"
        checkTone = 4
        tvCheck.text = checkMsg
        tvCheck.setTextColor(toneColor(checkTone))
        Thread {
            val t0 = System.nanoTime()
            val (msg, tone) = try {
                val conn = URL("https://github.com/").openConnection() as HttpsURLConnection
                conn.connectTimeout = 6000
                conn.readTimeout = 6000
                conn.requestMethod = "HEAD"
                conn.instanceFollowRedirects = false
                val code = conn.responseCode
                val ms = ((System.nanoTime() - t0) / 1_000_000L).toInt()
                conn.disconnect()
                val via = if (Engine.running) "经本机优选" else "直连"
                when {
                    code !in 200..399 -> "GitHub 异常（HTTP $code）· $ms ms · $via" to 2
                    ms < 900 -> "GitHub 良好 · $ms ms · $via" to 1
                    ms < 2500 -> "GitHub 一般 · $ms ms · $via" to 2
                    else -> "GitHub 偏慢 · $ms ms · $via，建议开启加速" to 2
                }
            } catch (e: Exception) {
                "GitHub 直连失败（${e.javaClass.simpleName}）· 可尝试开启加速" to 3
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    checkMsg = msg
                    checkTone = tone
                    tvCheck.text = msg
                    tvCheck.setTextColor(toneColor(tone))
                }
            }
        }.start()
    }

    // ---------- 开关 ----------
    private fun onToggle() {
        if (Engine.running) {
            startService(Intent(this, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_STOP))
            handler.postDelayed({ refreshUi() }, 200)
        } else {
            val prep = VpnService.prepare(this)
            if (prep != null) {
                startActivityForResult(prep, REQ_VPN)
            } else {
                startAccelService()
            }
        }
    }

    private fun startAccelService() {
        val i = Intent(this, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_START)
        startForegroundService(i)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VPN) {
            if (resultCode == RESULT_OK) {
                startAccelService()
            } else {
                Toast.makeText(this, "已取消 VPN 授权，未开启加速", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ---------- 刷新界面 ----------
    private fun refreshUi() {
        val running = Engine.running

        dotStatus.background = dotBg(if (running) cGreen else Color.parseColor("#94A3B8"))
        tvStatus.text = if (running) "已开启 · DNS 优选运行中" else "未开启"
        tvStatusDesc.text = if (running) {
            "只为 GitHub 与学术站优选线路，其它流量不经过本应用；点「关闭加速」即恢复。"
        } else {
            "点「开启加速」，只接管域名解析，为 GitHub 与学术站挑延迟最低的官方 IP。"
        }
        if (running) {
            btnToggle.text = "关闭加速"
            btnToggle.setTextColor(if (ef) cInk else cBlue)
            btnToggle.background = boxBg(
                Color.WHITE, if (ef) cInk else cBlue,
                if (ef) 2 else 1, if (ef) 2 else 14
            )
        } else {
            btnToggle.text = "开启加速"
            btnToggle.setTextColor(if (ef) cInk else Color.WHITE)
            btnToggle.background = boxBg(
                if (ef) cYellow else cBlue, if (ef) cInk else null,
                if (ef) 2 else 1, if (ef) 2 else 14
            )
        }

        val snap = Engine.resolver?.snapshot() ?: emptyMap()
        val good = snap.entries.filter { it.value.ok && it.value.ip != null }
        tvStatDomains.text = good.size.toString()
        tvStatAvg.text = if (good.isEmpty()) "—" else "${good.map { it.value.ms }.average().toInt()} ms"
        tvStatQueries.text = Engine.queries.get().toString()

        tvNodes.text = when {
            !running -> "开启后访问 GitHub 或学术站时自动测速选路"
            good.isEmpty() -> "正在预热核心域名… 访问网站后这里会出现优选节点"
            else -> good.sortedBy { it.key }.take(10)
                .joinToString("\n") { "${it.key}  →  ${it.value.ip}  ·  ${it.value.ms} ms" }
        }
        tvNodes.setTextColor(if (good.isEmpty()) cSub else cInk)
    }

    // ---------- 引导 ----------
    private fun showGuide() {
        val msg = """
            1  启动自检
            打开 App 自动检测一次 GitHub 连通性，之后不再反复检测；需要时点「重新检测」。

            2  开启加速
            点「开启加速」，首次会弹出系统 VPN 授权，允许即可。它只接管域名解析这一个小口子，不转发你的其它流量，不装证书、不需要 root。

            3  优选线路
            访问 GitHub 或学术站时自动测速，挑证书有效、后端正确、延迟最低的官方 IP；在「当前优选节点」里能看到结果。

            4  关闭即恢复
            点「关闭加速」或断开通知栏常驻通知，网络立即还原。若发现联网异常，先确认本 App 已关闭；同一时间只能启用一个 VPN。

            5  界面风格
            右上角「◐ 原版 / ◐ 仿终末地」一键切换：原版浅蓝白一直保留，仿终末地风格是纸白 / 墨黑 / 信号黄，选择会记住。
        """.trimIndent()
        AlertDialog.Builder(this)
            .setTitle("快速上手（5 步）")
            .setMessage(msg)
            .setPositiveButton("知道了") { d, _ -> d.dismiss() }
            .show()
    }

    private fun confirmUninstall() {
        AlertDialog.Builder(this)
            .setTitle("完全卸载 GitHub 加速器？")
            .setMessage("将先关闭内置加速（断开 VPN），清除偏好设置与缓存，然后打开系统卸载确认。确认卸载后，应用及其数据会被系统彻底移除。")
            .setNegativeButton("取消", null)
            .setPositiveButton("继续卸载") { _, _ -> performFullUninstall() }
            .show()
    }

    private fun performFullUninstall() {
        try { startService(Intent(this, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_STOP)) } catch (_: Exception) {}
        try { getSharedPreferences("accel_prefs", Context.MODE_PRIVATE).edit().clear().apply() } catch (_: Exception) {}
        try { cacheDir.deleteRecursively() } catch (_: Exception) {}
        try { getExternalFilesDir(null)?.deleteRecursively() } catch (_: Exception) {}
        handler.postDelayed({
            try {
                startActivity(Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                Toast.makeText(this, "无法打开系统卸载界面，请到系统设置 → 应用管理中卸载", Toast.LENGTH_LONG).show()
            }
        }, 400)
    }

    companion object {
        private const val REQ_VPN = 1001
    }
}
