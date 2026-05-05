package com.monitor

import android.os.Looper
import android.os.SystemClock

/**
 * 锁竞争检测（启发式）。
 * 仅在消息已超时（>500ms）且主线程为 BLOCKED 状态时触发。
 */
object LockContentionMonitor {

    data class ContentionEvent(
        val timestampMs: Long,
        val blockedFrame: String,
        val ownerThreadName: String?
    )

    /**
     * 检测主线程是否正在等待锁。
     * 返回 ContentionEvent 当主线程为 BLOCKED 状态，否则返回 null。
     */
    fun sample(): ContentionEvent? {
        val mainThread = Looper.getMainLooper().thread
        if (mainThread.state != Thread.State.BLOCKED) return null

        val stack = mainThread.stackTrace
        for (frame in stack) {
            val frameStr = frame.toString()
            if (frameStr.contains("waiting to lock") || frameStr.contains("waiting on")) {
                // 尝试定位锁持有者线程
                var ownerName: String? = null
                val allStacks = Thread.getAllStackTraces()
                for ((thread, threadStack) in allStacks) {
                    if (thread == mainThread) continue
                    if (thread.state == Thread.State.RUNNABLE
                        || thread.state == Thread.State.TIMED_WAITING
                    ) {
                        for (tf in threadStack) {
                            if (tf.className == frame.className
                                && tf.methodName == frame.methodName
                            ) {
                                ownerName = thread.name
                                break
                            }
                        }
                        if (ownerName != null) break
                    }
                }

                return ContentionEvent(
                    timestampMs = SystemClock.uptimeMillis(),
                    blockedFrame = frameStr,
                    ownerThreadName = ownerName
                )
            }
        }
        return null
    }
}
