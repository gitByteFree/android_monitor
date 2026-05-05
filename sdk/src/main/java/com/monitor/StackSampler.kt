package com.monitor

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Message
import android.os.SystemClock

/**
 * 耗时消息堆栈采样器。
 * 采用与系统 ANR 超时监控相同的时间对齐方案：
 * - 消息开始时设置超时检测（默认 500ms）
 * - 超时后若消息仍在执行 → 抓取主线程堆栈 → 重新设置下一次超时
 * - 消息结束时取消检测
 */
object StackSampler {

    private const val SAMPLE_INTERVAL_MS = 500L

    private var samplerThread: HandlerThread? = null
    private var samplerHandler: Handler? = null

    @Volatile private var messageRunning = false
    @Volatile private var targetTimeMs: Long = 0

    private val stackSamples = mutableListOf<String>()

    private val sampleCheck = Runnable {
        if (!messageRunning) return@Runnable

        val now = SystemClock.uptimeMillis()
        if (now >= targetTimeMs) {
            captureMainThreadStack()
            if (messageRunning && now >= targetTimeMs) {
                targetTimeMs = now + SAMPLE_INTERVAL_MS
                samplerHandler?.sendMessageAtTime(Message.obtain(), targetTimeMs)
            }
        } else {
            samplerHandler?.sendMessageAtTime(Message.obtain(), targetTimeMs)
        }
    }

    fun init() {
        samplerThread = HandlerThread("MessageStackSampler").apply { start() }
        samplerHandler = Handler(samplerThread!!.looper) { _ ->
            sampleCheck.run()
            true
        }
    }

    /** 新消息开始 dispatch 时调用（主线程）。 */
    fun onMessageStart(startMs: Long) {
        messageRunning = true
        targetTimeMs = startMs + SAMPLE_INTERVAL_MS
        samplerHandler?.sendMessageAtTime(Message.obtain(), targetTimeMs)
    }

    /** 消息结束 dispatch 时调用（主线程）。 */
    fun onMessageEnd() {
        messageRunning = false
    }

    /** 获取并清空堆栈样本。 */
    @Synchronized
    fun drainStackSamples(): List<String> {
        val result = stackSamples.toList()
        stackSamples.clear()
        return result
    }

    /** 尝试从堆栈中提取业务代码来源。 */
    fun extractSourceHint(): String? {
        val stack = Looper.getMainLooper().thread.stackTrace
        for (e in stack) {
            val cls = e.className
            if (cls.startsWith("android.") || cls.startsWith("java.")
                || cls.startsWith("dalvik.") || cls.startsWith("com.monitor.")
                || cls.startsWith("sun.") || cls.startsWith("libcore.")
            ) continue
            return "$cls.${e.methodName}:${e.lineNumber}"
        }
        return null
    }

    fun shutdown() {
        samplerThread?.quitSafely()
        messageRunning = false
    }

    private fun captureMainThreadStack() {
        val stack = Looper.getMainLooper().thread.stackTrace
        val sb = StringBuilder()
        sb.append("--- stack sample @ ${SystemClock.uptimeMillis()} ---\n")

        // 检查锁竞争
        val contention = LockContentionMonitor.sample()
        if (contention != null) {
            sb.append("  [CONTENTION] blocked on: ${contention.blockedFrame}\n")
            if (contention.ownerThreadName != null) {
                sb.append("  [CONTENTION] lock owner: ${contention.ownerThreadName}\n")
            }
        }

        for (i in 3 until stack.size.coerceAtMost(30)) {
            sb.append("  at ${stack[i]}\n")
        }

        synchronized(this) {
            if (stackSamples.size < 20) {
                stackSamples += sb.toString()
            }
        }
    }
}
