package com.aiphile.accelerator

import java.util.concurrent.atomic.AtomicInteger

/** 服务和界面共享的轻量状态 */
object Engine {
    @Volatile
    var running: Boolean = false

    @Volatile
    var startedAt: Long = 0L

    @Volatile
    var resolver: Resolver? = null

    val queries = AtomicInteger(0)
    val optimized = AtomicInteger(0)

    fun markRunning(r: Resolver) {
        resolver = r
        startedAt = System.currentTimeMillis()
        running = true
    }

    fun markStopped() {
        running = false
        resolver = null
        startedAt = 0L
        queries.set(0)
        optimized.set(0)
    }
}