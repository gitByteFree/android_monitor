package com.monitor

import android.os.Debug
import android.os.Looper
import android.os.SystemClock
import com.monitor.model.DispatchRecord

/**
 * 通过 Looper.setMessageLogging(Printer) 注入来监控每条消息的 dispatch 耗时。
 *
 * 相比普通 app 实现：
 * - CPU 计时使用 Debug.threadCpuTimeNanos()（隐藏 API，系统 app 可调用），
 *   避免每次消息读取 /proc/self/task/{tid}/stat 的文件 IO
 * - 字符串解析优化为单次扫描，减少 substring/indexOf 分配
 */
class LooperHook(private val aggregator: DataAggregator) {

    // 当前消息调度状态
    private var dispatchStartMs: Long = 0
    private var dispatchStartCpuNs: Long = 0
    private var currentTarget: String = ""
    private var currentWhat: Int = 0
    private var currentClassification: String = ""

    // IDLE 状态跟踪
    private var lastDispatchEndMs: Long = 0

    fun install() {
        Looper.getMainLooper().setMessageLogging { msg ->
            when {
                msg == null -> {}
                msg.startsWith(DISPATCH_START) -> onDispatchStart(msg)
                msg.startsWith(DISPATCH_END) -> onDispatchEnd(msg)
            }
        }
    }

    private fun onDispatchStart(logLine: String) {
        dispatchStartMs = SystemClock.uptimeMillis()
        dispatchStartCpuNs = threadCpuTimeNanos()

        val (target, what) = parseStartLog(logLine)
        val classification = MessageClassifier.classifyByTargetName(target, what)
        currentTarget = target
        currentWhat = what
        currentClassification = classification

        TraceIntegration.onDispatchStart(classification, what)

        // 计算与上一条消息结束之间的 IDLE 间隔
        if (lastDispatchEndMs > 0) {
            val idleGap = dispatchStartMs - lastDispatchEndMs
            if (idleGap > 50) {
                aggregator.onIdle(idleGap, lastDispatchEndMs)
            }
        }

        StackSampler.onMessageStart(dispatchStartMs)
    }

    private fun onDispatchEnd(logLine: String) {
        TraceIntegration.onDispatchEnd()

        val dispatchEndMs = SystemClock.uptimeMillis()
        val dispatchEndCpuNs = threadCpuTimeNanos()

        val wallMs = (dispatchEndMs - dispatchStartMs).coerceAtLeast(0)
        val cpuMs = ((dispatchEndCpuNs - dispatchStartCpuNs) / 1_000_000L).coerceAtLeast(0)

        StackSampler.onMessageEnd()

        val summary = DispatchRecord.MsgSummary(
            target = currentTarget,
            what = currentWhat,
            callback = null,
            wallMs = wallMs,
            classification = currentClassification
        )

        aggregator.addMessage(summary, wallMs, cpuMs, dispatchStartMs, currentClassification)
        lastDispatchEndMs = dispatchEndMs
    }

    /**
     * 解析 ">>>>> Dispatching to Handler (com.xxx) {callback}: what" 格式的日志。
     * 单次扫描提取 target 类名和 what 值。
     */
    private fun parseStartLog(log: String): Pair<String, Int> {
        val prefixLen = 22 // ">>>>> Dispatching to "
        val len = log.length

        // 定位括号提取类名
        val parenStart = log.indexOf('(', prefixLen)
        val parenEnd = log.indexOf(')', if (parenStart >= 0) parenStart + 1 else len)

        val target = when {
            parenStart >= 0 && parenEnd > parenStart ->
                log.substring(parenStart + 1, parenEnd)
            else -> {
                // 回退：提取 Handler 类型名（括号前的部分）
                val braceStart = log.indexOf('{', prefixLen)
                val end = if (braceStart >= 0) braceStart else len
                log.substring(prefixLen, end).trim()
            }
        }

        // 提取 what 值（最后一个 ':' 后面的数字）
        val colonIdx = log.lastIndexOf(':')
        val what = if (colonIdx >= 0 && colonIdx + 1 < len) {
            var end = len
            if (log[len - 1] == '}') end = len - 1
            log.substring(colonIdx + 1, end).trim().toIntOrNull() ?: 0
        } else 0

        return target to what
    }

    companion object {
        private const val DISPATCH_START = ">>>>> Dispatching"
        private const val DISPATCH_END = "<<<<< Finished"

        // Debug.threadCpuTimeNanos() 缓存
        private var threadCpuTimeMethod: java.lang.reflect.Method? = null
        private var threadCpuTimeAvailable = false

        init {
            try {
                threadCpuTimeMethod = Debug::class.java
                    .getDeclaredMethod("threadCpuTimeNanos")
                threadCpuTimeMethod?.isAccessible = true
                threadCpuTimeAvailable = true
            } catch (_: Exception) {
                threadCpuTimeAvailable = false
            }
        }

        /** 获取当前线程 CPU 时间（纳秒），回退到 /proc 读取。 */
        fun threadCpuTimeNanos(): Long {
            if (threadCpuTimeAvailable) {
                try {
                    return (threadCpuTimeMethod!!.invoke(null) as Long)
                } catch (_: Exception) {}
            }
            // 回退：使用 SystemClock（精度较低但可用）
            return SystemClock.currentThreadTimeMillis() * 1_000_000L
        }

        /**
         * 使用公开 API 获取 CPU 时间（毫秒），供外部使用。
         * 相比 Debug.threadCpuTimeNanos()，SystemClock.currentThreadTimeMillis()
         * 仅计用户态时间，不包含内核态，但在回退场景下是可接受的近似。
         */
        fun threadCpuTimeMs(): Long = threadCpuTimeNanos() / 1_000_000L
    }
}
