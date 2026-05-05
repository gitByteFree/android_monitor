package com.monitor

import android.os.Trace

/**
 * Perfetto/Systrace 集成包装器。
 * 所有调用由 Trace.isEnabled() 门控，未抓取 trace 时零开销（单次 boolean 检查）。
 *
 * 隐藏 API 说明（系统 app 可访问）：
 * - Trace.traceCounter(long tag, String name, int value) — 创建 counter track
 * - Trace.beginAsyncSection(String, int) / endAsyncSection(String, int) — 异步 slice
 * - Trace.TRACE_TAG_APP = 1L << 12
 *
 * 使用反射访问隐藏 API，避免编译时依赖。
 */
object TraceIntegration {

    private val traceTagApp = 1L shl 12

    private var traceCounterMethod: java.lang.reflect.Method? = null
    private var beginAsyncMethod: java.lang.reflect.Method? = null
    private var endAsyncMethod: java.lang.reflect.Method? = null
    private var traceEnabled = false

    init {
        try {
            traceCounterMethod = Trace::class.java.getDeclaredMethod(
                "traceCounter", Long::class.javaPrimitiveType,
                String::class.java, Int::class.javaPrimitiveType
            )
            traceCounterMethod?.isAccessible = true

            beginAsyncMethod = Trace::class.java.getDeclaredMethod(
                "beginAsyncSection", String::class.java, Int::class.javaPrimitiveType
            )
            beginAsyncMethod?.isAccessible = true

            endAsyncMethod = Trace::class.java.getDeclaredMethod(
                "endAsyncSection", String::class.java, Int::class.javaPrimitiveType
            )
            endAsyncMethod?.isAccessible = true

            traceEnabled = true
        } catch (_: Exception) {
            traceEnabled = false
        }
    }

    /** 消息 dispatch 开始。 */
    fun onDispatchStart(classification: String, what: Int) {
        if (!Trace.isEnabled()) return
        Trace.beginSection("MSG:${classification}:${what}")
    }

    /** 消息 dispatch 结束。 */
    fun onDispatchEnd() {
        if (!Trace.isEnabled()) return
        Trace.endSection()
    }

    /** 积压消息计数 counter track。 */
    fun traceBacklogCount(count: Int) {
        if (!Trace.isEnabled() || !traceEnabled) return
        try {
            traceCounterMethod?.invoke(null, traceTagApp, "msg_backlog", count)
        } catch (_: Exception) {}
    }

    /** PSS 内存 counter track。 */
    fun tracePss(pssKb: Long) {
        if (!Trace.isEnabled() || !traceEnabled) return
        try {
            traceCounterMethod?.invoke(null, traceTagApp, "pss_kb", pssKb.toInt())
        } catch (_: Exception) {}
    }

    /** Barrier 持续时间 counter。 */
    fun traceBarrierDuration(durationMs: Long) {
        if (!Trace.isEnabled() || !traceEnabled) return
        try {
            traceCounterMethod?.invoke(null, traceTagApp, "barrier_duration_ms", durationMs.toInt())
        } catch (_: Exception) {}
    }

    /** 慢消息异步 trace slice 开始。cookie 使用消息 what 值作为标识。 */
    fun beginSlowMessage(what: Int, cookie: Int) {
        if (!Trace.isEnabled() || !traceEnabled) return
        try {
            beginAsyncMethod?.invoke(null, "SLOW_MSG:${what}", cookie)
        } catch (_: Exception) {}
    }

    /** 慢消息异步 trace slice 结束。 */
    fun endSlowMessage(cookie: Int) {
        if (!Trace.isEnabled() || !traceEnabled) return
        try {
            endAsyncMethod?.invoke(null, "SLOW_MSG", cookie)
        } catch (_: Exception) {}
    }

    /** Barrier 异步 trace slice。 */
    fun beginBarrier(cookie: Int) {
        if (!Trace.isEnabled() || !traceEnabled) return
        try {
            beginAsyncMethod?.invoke(null, "BARRIER", cookie)
        } catch (_: Exception) {}
    }

    fun endBarrier(cookie: Int) {
        if (!Trace.isEnabled() || !traceEnabled) return
        try {
            endAsyncMethod?.invoke(null, "BARRIER", cookie)
        } catch (_: Exception) {}
    }
}
