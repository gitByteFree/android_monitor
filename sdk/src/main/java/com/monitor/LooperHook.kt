package com.monitor

import android.os.Looper
import android.os.SystemClock
import com.monitor.model.DispatchRecord

/**
 * 通过 Looper.setMessageLogging(Printer) 注入来监控每条消息的 dispatch 耗时。
 * 原理：Looper.loop() 在 dispatchMessage 前后各输出一条日志。
 * - 开始标志: ">>>>> Dispatching to {target} {callback}: {what}"
 * - 结束标志: "<<<<< Finished to {target} {callback}"
 */
class LooperHook(private val aggregator: DataAggregator) {

    private val cpuReader = CpuTimeReader()

    // 当前消息调度状态
    private var dispatchStartMs: Long = 0
    private var dispatchStartCpuMs: Long = 0
    private var currentTarget: String = ""
    private var currentWhat: Int = 0
    private var currentClassification: String = ""

    // IDLE 状态跟踪
    private var lastDispatchEndMs: Long = 0

    /** 注入 Printer 到主线程 Looper，启动监控。 */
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
        dispatchStartCpuMs = cpuReader.getCpuTimeMs()

        // 解析日志获取消息信息
        val (target, what) = parseStartLog(logLine)
        currentTarget = target
        currentWhat = what
        currentClassification = MessageClassifier.classifyByTargetName(target, what)

        // 计算与上一条消息结束之间的 IDLE 间隔
        if (lastDispatchEndMs > 0) {
            val idleGap = dispatchStartMs - lastDispatchEndMs
            if (idleGap > 50) {
                aggregator.onIdle(idleGap, lastDispatchEndMs)
            }
        }

        // 通知 StackSampler 新消息开始
        StackSampler.onMessageStart(dispatchStartMs)
    }

    private fun onDispatchEnd(logLine: String) {
        val dispatchEndMs = SystemClock.uptimeMillis()
        val dispatchEndCpuMs = cpuReader.getCpuTimeMs()

        val wallMs = (dispatchEndMs - dispatchStartMs).coerceAtLeast(0)
        val cpuMs = (dispatchEndCpuMs - dispatchStartCpuMs).coerceAtLeast(0)

        // 通知 StackSampler 消息结束
        StackSampler.onMessageEnd()

        // 生成消息摘要
        val summary = DispatchRecord.MsgSummary(
            target = currentTarget,
            what = currentWhat,
            callback = null,
            wallMs = wallMs,
            classification = currentClassification
        )

        // 送入聚合器
        aggregator.addMessage(summary, wallMs, cpuMs, dispatchStartMs, currentClassification)

        lastDispatchEndMs = dispatchEndMs
    }

    /**
     * 解析 ">>>>> Dispatching to Handler (com.xxx) {callback}: what" 格式的日志。
     */
    private fun parseStartLog(log: String): Pair<String, Int> {
        var target = "unknown"
        var what = 0

        try {
            val handlerStart = log.indexOf("Dispatching to ")
            if (handlerStart >= 0) {
                var rest = log.substring(handlerStart + "Dispatching to ".length)
                // rest = "Handler (com.xxx.Handler) {callback}: what"
                val parenStart = rest.indexOf('(')
                val parenEnd = rest.indexOf(')')
                target = if (parenStart >= 0 && parenEnd > parenStart) {
                    rest.substring(parenStart + 1, parenEnd)
                } else {
                    val braceStart = rest.indexOf('{')
                    val colonEnd = rest.indexOf(':')
                    when {
                        braceStart >= 0 -> rest.substring(0, braceStart).trim()
                        colonEnd >= 0 -> rest.substring(0, colonEnd).trim()
                        else -> rest.trim()
                    }
                }

                // 提取 what（: 后面的数字）
                val colonIdx = rest.lastIndexOf(':')
                if (colonIdx >= 0 && colonIdx + 1 < rest.length) {
                    var whatStr = rest.substring(colonIdx + 1).trim()
                    if (whatStr.endsWith("}")) whatStr = whatStr.substring(0, whatStr.length - 1)
                    what = whatStr.toIntOrNull() ?: 0
                }
            }
        } catch (_: Exception) {
            target = "parse_error"
        }

        return target to what
    }

    companion object {
        private const val DISPATCH_START = ">>>>> Dispatching"
        private const val DISPATCH_END = "<<<<< Finished"
    }
}
