package com.aiphile.accelerator

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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

    private val cBg = Color.parseColor("#F4F7FD")
    private val cInk = Color.parseColor("#0B1220")
    private val cSub = Color.parseColor("#64748B")
    private val cLine = Color.parseColor("#E2E8F5")
    private val cBlue = Color.parseColor("#2563EB")
    private val cBlueSoft = Color.parseColor("#EAF1FF")
    private val cGreen = Color.parseColor("#10B981")
    private val cAmber = Color.parseColor("#F59E0B")
    private val cRed = Color.parseColor("#EF4444")

    private lateinit var dotStatus: View
    private lateinit var tvStatus: TextView
    private lateinit var tvStatusDesc: TextView
    private lateinit var btnToggle: TextView
    private lateinit var tvCheck: TextView
    private lateinit var tvStatDomains: TextView
    private lateinit var tvStatAvg: TextView
    private lateinit var tvStatQueries: TextView
    private lateinit var tvNodes: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refreshUi()
            handler.postDelayed(this, 800)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        runSelfCheck()

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2002)
        }

        val prefs = getSharedPreferences("accel_prefs", Context.MODE_PRIVATE)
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

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(16), dp(18), dp(16))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(20).toFloat()
            setColor(Color.WHITE)
            setStroke(dp(1), cLine)
        }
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
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14).toFloat()
            setColor(bg)
            if (stroke != null) setStroke(dp(1), stroke)
        }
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
        titles.addView(label("网络加速器", 20f, cInk, true))
        titles.addView(label("Android · DNS 优选", 12f, cSub))
        val guideBtn = pill("? 引导", 13f, Color.WHITE, cBlue, cLine, padV = 8, padH = 14).apply {
            setOnClickListener { showGuide() }
        }
        header.addView(icon)
        header.addView(titles)
        header.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        header.addView(guideBtn)
        root.addView(header)

        // ---------- 状态卡 ----------
        val statusCard = card()
        val statusRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        dotStatus = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(8) }
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#94A3B8")) }
        }
        tvStatus = label("未开启", 16f, cInk, true)
        statusRow.addView(dotStatus)
        statusRow.addView(tvStatus)
        statusCard.addView(statusRow)

        tvStatusDesc = label("", 13f, cSub)
        statusCard.addView(marginTop(tvStatusDesc, 8))

        btnToggle = pill("开启加速", 16f, cBlue, Color.WHITE, padV = 14).apply {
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
        tvCheck = label("打开时自动检测一次 GitHub 连通性", 13f, cSub)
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

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            setBackgroundColor(cBg)
            addView(root)
        }
        setContentView(scroll)
    }

    private fun addStat(parent: LinearLayout, title: String, rightGap: Boolean): TextView {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(1), cLine)
            }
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

    // ---------- 自检 ----------
    private fun runSelfCheck() {
        tvCheck.text = "检测中…"
        tvCheck.setTextColor(cSub)
        Thread {
            val t0 = System.nanoTime()
            val (msg, color) = try {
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
                    code !in 200..399 -> "GitHub 异常（HTTP $code）· $ms ms · $via" to cAmber
                    ms < 900 -> "GitHub 良好 · $ms ms · $via" to cGreen
                    ms < 2500 -> "GitHub 一般 · $ms ms · $via" to cAmber
                    else -> "GitHub 偏慢 · $ms ms · $via，建议开启加速" to cAmber
                }
            } catch (e: Exception) {
                "GitHub 直连失败（${e.javaClass.simpleName}）· 可尝试开启加速" to cRed
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    tvCheck.text = msg
                    tvCheck.setTextColor(color)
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

        dotStatus.background.setTint(if (running) cGreen else Color.parseColor("#94A3B8"))
        tvStatus.text = if (running) "已开启 · DNS 优选运行中" else "未开启"
        tvStatusDesc.text = if (running) {
            "只为 GitHub 与学术站优选线路，其它流量不经过本应用；点「关闭加速」即恢复。"
        } else {
            "点「开启加速」，只接管域名解析，为 GitHub 与学术站挑延迟最低的官方 IP。"
        }
        if (running) {
            btnToggle.text = "关闭加速"
            btnToggle.setTextColor(cBlue)
            btnToggle.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(1), cBlue)
            }
        } else {
            btnToggle.text = "开启加速"
            btnToggle.setTextColor(Color.WHITE)
            btnToggle.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(cBlue)
            }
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
        """.trimIndent()
        AlertDialog.Builder(this)
            .setTitle("快速上手（4 步）")
            .setMessage(msg)
            .setPositiveButton("知道了") { d, _ -> d.dismiss() }
            .show()
    }

    companion object {
        private const val REQ_VPN = 1001
    }
}