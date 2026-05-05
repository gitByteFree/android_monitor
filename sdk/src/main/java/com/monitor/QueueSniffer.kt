package com.monitor

import android.os.Looper
import android.os.Message
import android.os.MessageQueue
import android.os.SystemClock
import com.monitor.model.QueueSnapshot
import java.lang.reflect.Field

/**
 * 消息队列检测器：直接访问 MessageQueue 内部字段（系统 app 不受非 SDK 接口限制）。
 *
 * 相比普通 app 反射实现：
 * - Field 对象缓存为 companion object 常量（类加载时初始化一次）
 * - 使用 getInt/getLong 避免自动装箱
 * - 无 try/catch（字段在 API 29+ 保证存在）
 */
class QueueSniffer {

    private val mainQueue: MessageQueue = Looper.getMainLooper().queue
    private var barrierFirstSeenMs: Long = 0

    fun takeSnapshot(): QueueSnapshot {
        val now = SystemClock.uptimeMillis()

        val fMessages = mMessages ?: return QueueSnapshot(now, -1, false, 0, 0, isPolling = false)
        val fTarget = target ?: return QueueSnapshot(now, -1, false, 0, 0, isPolling = false)
        val fNext = next ?: return QueueSnapshot(now, -1, false, 0, 0, isPolling = false)
        val fWhen = whenField ?: return QueueSnapshot(now, -1, false, 0, 0, isPolling = false)
        val fWhat = what ?: return QueueSnapshot(now, -1, false, 0, 0, isPolling = false)
        val fFlags = flags ?: return QueueSnapshot(now, -1, false, 0, 0, isPolling = false)
        val fCallback = callback ?: return QueueSnapshot(now, -1, false, 0, 0, isPolling = false)

        val head = fMessages.get(mainQueue) as? Message
        if (head == null) {
            return QueueSnapshot(now, 0, false, 0, 0, isPolling = isQueuePolling())
        }

        val headTarget = fTarget.get(head)
        val isBarrier = (headTarget == null)

        if (isBarrier) {
            if (barrierFirstSeenMs == 0L) barrierFirstSeenMs = now
        } else {
            barrierFirstSeenMs = 0
        }

        val barrierDuration = if (isBarrier) now - barrierFirstSeenMs else 0

        // 遍历链表收集待调度消息
        var current: Any? = if (isBarrier) fNext.get(head) else head
        val pendingList = mutableListOf<QueueSnapshot.PendingMsg>()
        var count = 0

        while (current != null && count < MAX_PENDING_SCAN) {
            val msg = current as Message
            val t = fTarget.get(msg)
            val whenVal = fWhen.getLong(msg)
            val whatVal = fWhat.getInt(msg)
            val flagsVal = fFlags.getInt(msg)
            val cb = fCallback.get(msg)

            pendingList += QueueSnapshot.PendingMsg(
                target = (t as? Any)?.javaClass?.name,
                what = whatVal,
                when_ = whenVal,
                isAsync = (flagsVal and FLAG_ASYNCHRONOUS) != 0,
                isBarrier = t == null,
                hasCallback = cb != null
            )
            count++
            current = fNext.get(msg)
        }

        // 继续扫描剩余消息数（不保存详情）
        while (current != null) {
            count++
            current = fNext.get(current as Message)
        }

        val firstBlockedMs = if (pendingList.isNotEmpty()) {
            val firstWhen = pendingList[0].when_
            if (firstWhen <= now) now - firstWhen else 0
        } else 0L

        return QueueSnapshot(
            timestamp = now,
            pendingCount = count,
            barrierDetected = isBarrier,
            barrierDurationMs = barrierDuration,
            firstPendingBlockedMs = firstBlockedMs,
            isPolling = isQueuePolling(),
            pendingMessages = pendingList
        )
    }

    private fun isQueuePolling(): Boolean {
        return try {
            isPollingMethod?.invoke(mainQueue) as? Boolean ?: false
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val MAX_PENDING_SCAN = 20
        private const val FLAG_ASYNCHRONOUS = 1

        // 缓存 Field 对象（类加载时初始化，系统 app 不受非 SDK 接口限制）
        // 非系统 app 可能无法通过 isAccessible 检查而抛出异常
        private val mMessages: Field? = try {
            MessageQueue::class.java.getDeclaredField("mMessages").apply { isAccessible = true }
        } catch (_: Exception) { null }

        private val next: Field? = try {
            Message::class.java.getDeclaredField("next").apply { isAccessible = true }
        } catch (_: Exception) { null }

        private val target: Field? = try {
            Message::class.java.getDeclaredField("target").apply { isAccessible = true }
        } catch (_: Exception) { null }

        private val whenField: Field? = try {
            Message::class.java.getDeclaredField("when").apply { isAccessible = true }
        } catch (_: Exception) { null }

        private val what: Field? = try {
            Message::class.java.getDeclaredField("what").apply { isAccessible = true }
        } catch (_: Exception) { null }

        private val flags: Field? = try {
            Message::class.java.getDeclaredField("flags").apply { isAccessible = true }
        } catch (_: Exception) { null }

        private val callback: Field? = try {
            Message::class.java.getDeclaredField("callback").apply { isAccessible = true }
        } catch (_: Exception) { null }

        private val isPollingMethod = try {
            MessageQueue::class.java.getDeclaredMethod("isPolling").apply { isAccessible = true }
        } catch (_: Exception) { null }

        val isAvailable: Boolean get() = mMessages != null && next != null && target != null
    }
}
