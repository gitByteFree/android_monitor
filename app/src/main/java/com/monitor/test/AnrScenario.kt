package com.monitor.test

import android.os.Handler
import android.os.Looper
import android.os.MessageQueue
import android.util.Log
import com.monitor.MessageMonitor

/**
 * ANR 场景触发工具。每个方法模拟一种可能导致 ANR 的情况。
 */
object AnrScenario {

    private const val TAG = "AnrScenario"
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * 场景1：消息积压 — 快速向主线程 post 大量延迟消息，使队列积压超过阈值。
     * SDK 每 100ms 检测队列，发现 pending > 50 会自动触发 dump。
     */
    fun triggerMessageBacklog(onStatus: (String) -> Unit) {
        onStatus("正在向主线程投递 300 条延迟消息...")
        val now = android.os.SystemClock.uptimeMillis()
        for (i in 0 until 300) {
            mainHandler.sendMessageAtTime(
                android.os.Message.obtain(mainHandler, i),
                now + 5000 + i * 20L  // 延迟 5-11 秒执行
            )
        }
        onStatus("已投递 300 条消息到队列，观察积压情况\n" +
                "SDK 将在 pending > 50 时自动 dump")
        Log.i(TAG, "消息积压场景已触发：300 条消息 pending")
    }

    /**
     * 场景2：慢消息 — 主线程直接阻塞 10 秒。
     * SDK 会记录 SINGLE 类型，Wall ~10s，StackSampler 会抓取多次堆栈。
     */
    fun triggerSlowMessage(onStatus: (String) -> Unit) {
        onStatus("主线程即将阻塞 10 秒...")
        // 使用 post 让 UI 先更新，然后再阻塞
        mainHandler.post {
            onStatus("主线程阻塞中（10 秒）...")
            try {
                Thread.sleep(10000)
            } catch (_: InterruptedException) {}
            onStatus("慢消息执行完毕。检查 dump 中的 SINGLE 记录")
            Log.i(TAG, "慢消息场景完成：10s 主线程阻塞")
        }
        // 阻塞结束后手动 dump
        mainHandler.postDelayed({
            MessageMonitor.dump("slow_msg_test")
            onStatus("已触发 dump: slow_msg_test")
        }, 10100)
    }

    /**
     * 场景3：屏障假死 — 发送同步屏障但不移除，导致所有同步消息被阻塞。
     * 持续 15 秒后自动恢复。
     */
    fun triggerBarrierDeadlock(onStatus: (String) -> Unit) {
        onStatus("正在设置同步屏障...")
        try {
            val queue = Looper.getMainLooper().queue
            val postBarrierMethod = MessageQueue::class.java
                .getDeclaredMethod("postSyncBarrier")
            postBarrierMethod.isAccessible = true
            val barrierToken = postBarrierMethod.invoke(queue) as Int

            onStatus("同步屏障已设置 (token=$barrierToken)\n" +
                    "所有后续同步消息将被阻塞 15 秒\n" +
                    "SDK QueueSniffer 将检测到 Barrier")

            Log.i(TAG, "屏障假死场景：barrier token=$barrierToken")

            // 15 秒后恢复
            mainHandler.postDelayed({
                try {
                    val removeBarrierMethod = MessageQueue::class.java
                        .getDeclaredMethod("removeSyncBarrier", Int::class.javaPrimitiveType)
                    removeBarrierMethod.isAccessible = true
                    removeBarrierMethod.invoke(queue, barrierToken)
                    onStatus("屏障已移除，队列恢复正常")
                    MessageMonitor.dump("barrier_test")
                    onStatus("已触发 dump: barrier_test")
                    Log.i(TAG, "屏障假死场景完成：barrier 已移除")
                } catch (e: Exception) {
                    onStatus("移除屏障失败: ${e.message}")
                    Log.e(TAG, "移除屏障失败", e)
                }
            }, 15000)
        } catch (e: Exception) {
            onStatus("设置屏障失败: ${e.message}")
            Log.e(TAG, "设置屏障失败", e)
        }
    }

    /**
     * 场景4：锁竞争 — 后台线程持有锁 5 秒，主线程尝试获取同一把锁。
     * SDK StackSampler 会检测到主线程 BLOCKED 状态，记录 CONTENTION 类型。
     */
    fun triggerLockContention(onStatus: (String) -> Unit) {
        val lock = Object()
        val latch = java.util.concurrent.CountDownLatch(1)

        // 后台线程持有锁
        Thread {
            synchronized(lock) {
                onStatus("后台线程已获取锁，持有 5 秒...")
                latch.countDown()
                try {
                    Thread.sleep(5000)
                } catch (_: InterruptedException) {}
                onStatus("后台线程即将释放锁")
            }
        }.apply {
            name = "LockHolder"
            start()
        }

        // 等待后台线程获取锁后，主线程尝试竞争
        try {
            latch.await()
        } catch (_: InterruptedException) {}

        // 主线程尝试获取锁（将阻塞约 5 秒）
        mainHandler.post {
            onStatus("主线程尝试获取锁（将 BLOCKED ~5s）...")
            val startMs = android.os.SystemClock.uptimeMillis()
            synchronized(lock) {
                val blockedMs = android.os.SystemClock.uptimeMillis() - startMs
                onStatus("锁已获取，阻塞了 ${blockedMs}ms")
                Log.i(TAG, "锁竞争场景完成：主线程 blocked ${blockedMs}ms")
            }
            MessageMonitor.dump("contention_test")
            onStatus("已触发 dump: contention_test")
        }
    }

    /**
     * 手动触发 dump，导出当前缓冲区数据用于分析。
     */
    fun manualDump(onStatus: (String) -> Unit) {
        val path = MessageMonitor.outputPath
        MessageMonitor.dump("manual")
        onStatus("Dump 已触发\n输出目录: $path")
        Log.i(TAG, "手动 dump 完成，输出: $path")
    }
}
