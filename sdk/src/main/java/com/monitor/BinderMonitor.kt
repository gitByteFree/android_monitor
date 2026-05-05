package com.monitor

import android.os.SystemClock
import java.util.regex.Pattern

/**
 * Binder 线程池压力检测。
 * 定期检查 binder 线程中阻塞比例，用于判断是否存在跨进程通信瓶颈。
 */
object BinderMonitor {

    private val binderThreadPattern = Pattern.compile("^Binder:.*")

    data class BinderState(
        val timestampMs: Long,
        val totalThreads: Int,
        val blockedThreads: Int
    ) {
        val busyRatio: Float
            get() = if (totalThreads > 0) blockedThreads.toFloat() / totalThreads else 0f
    }

    /** 采样 Binder 线程池状态。仅在检测到慢消息时调用以控制开销。 */
    fun sample(): BinderState {
        val now = SystemClock.uptimeMillis()
        val threads = Thread.getAllStackTraces()
        val binderThreads = threads.filterKeys { t ->
            binderThreadPattern.matcher(t.name).find()
        }

        var total = 0
        var blocked = 0
        for ((thread, stack) in binderThreads) {
            total++
            val topFrame = stack.firstOrNull()
            if (topFrame != null && (
                topFrame.methodName.contains("wait")
                    || topFrame.methodName.contains("block")
                    || thread.state == Thread.State.BLOCKED
                    || thread.state == Thread.State.WAITING
                    || thread.state == Thread.State.TIMED_WAITING
            )) {
                blocked++
            }
        }

        return BinderState(now, total, blocked)
    }
}
