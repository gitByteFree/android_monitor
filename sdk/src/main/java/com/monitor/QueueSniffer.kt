package com.monitor

import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.MessageQueue
import android.os.SystemClock
import com.monitor.model.QueueSnapshot

/**
 * 通过反射遍历 MessageQueue.mMessages 链表，检测：
 * 1. Barrier 消息（msg.target == null）
 * 2. 待调度消息积压情况
 * 3. 第一个待调度消息被 Block 的时长
 */
class QueueSniffer {

    private val mainQueue: MessageQueue = Looper.getMainLooper().queue
    private var barrierFirstSeenMs: Long = 0

    private val mMessagesField by lazy {
        MessageQueue::class.java.getDeclaredField("mMessages").apply { isAccessible = true }
    }
    private val targetField by lazy {
        Message::class.java.getDeclaredField("target").apply { isAccessible = true }
    }
    private val whenField by lazy {
        Message::class.java.getDeclaredField("when").apply { isAccessible = true }
    }
    private val flagsField by lazy {
        Message::class.java.getDeclaredField("flags").apply { isAccessible = true }
    }
    private val whatField by lazy {
        Message::class.java.getDeclaredField("what").apply { isAccessible = true }
    }
    private val nextField by lazy {
        Message::class.java.getDeclaredField("next").apply { isAccessible = true }
    }

    /**
     * 获取当前消息队列快照。
     * 注意：此方法应在主线程调用，不要做耗时操作。
     */
    fun takeSnapshot(): QueueSnapshot {
        val now = SystemClock.uptimeMillis()

        return try {
            val head = mMessagesField.get(mainQueue) as? Message
            if (head == null) {
                return QueueSnapshot(now, 0, false, 0, 0)
            }

            // 检查头部是否为 barrier
            val headTarget = targetField.get(head) as? Handler
            val isBarrier = (headTarget == null)

            if (isBarrier) {
                if (barrierFirstSeenMs == 0L) barrierFirstSeenMs = now
            } else {
                barrierFirstSeenMs = 0
            }

            val barrierDuration = if (isBarrier) now - barrierFirstSeenMs else 0

            // 遍历链表收集待调度消息
            var current: Message? = if (isBarrier) getNext(head) else head
            val pendingList = mutableListOf<QueueSnapshot.PendingMsg>()
            var count = 0

            while (current != null && count < MAX_PENDING_SCAN) {
                val target = targetField.get(current) as? Handler
                val whenVal = whenField.getLong(current)
                val whatVal = whatField.getInt(current)
                val flagsVal = flagsField.getInt(current)

                pendingList += QueueSnapshot.PendingMsg(
                    target = target?.javaClass?.name,
                    what = whatVal,
                    when_ = whenVal,
                    isAsync = (flagsVal and Message.FLAG_ASYNCHRONOUS) != 0,
                    isBarrier = target == null
                )
                count++
                current = getNext(current)
            }

            // 继续扫描剩余消息数（不保存详情）
            while (current != null) {
                count++
                current = getNext(current)
            }

            // 第一个待调度消息被 Block 时长
            val firstBlockedMs = if (pendingList.isNotEmpty()) {
                val firstWhen = pendingList[0].when_
                if (firstWhen <= now) now - firstWhen else 0
            } else 0L

            QueueSnapshot(
                timestamp = now,
                pendingCount = count,
                barrierDetected = isBarrier,
                barrierDurationMs = barrierDuration,
                firstPendingBlockedMs = firstBlockedMs,
                pendingMessages = pendingList
            )
        } catch (e: Exception) {
            // 反射失败时返回空快照
            QueueSnapshot(now, -1, false, 0, 0)
        }
    }

    private fun getNext(msg: Message): Message? =
        try { nextField.get(msg) as? Message } catch (_: Exception) { null }

    companion object {
        private const val MAX_PENDING_SCAN = 20
    }
}
