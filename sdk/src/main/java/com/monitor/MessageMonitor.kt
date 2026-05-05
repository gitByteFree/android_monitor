package com.monitor

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.Message
import com.monitor.model.DispatchRecord
import com.monitor.model.QueueSnapshot

/**
 * 主线程消息监控 SDK 入口。
 *
 * ## 快速开始
 * ```kotlin
 * // Application.onCreate() 中：
 * MessageMonitor.init(this)
 * MessageMonitor.start()
 *
 * // 需要 dump 数据时：
 * MessageMonitor.dump("manual")
 *
 * // 退出时：
 * MessageMonitor.stop()
 * ```
 *
 * ## 输出文件
 * Dump 文件存储在 `{filesDir}/message_monitor/dump_{reason}_{timestamp}.jsonl`，
 * 可通过 `MessageMonitor.outputPath` 获取目录路径。
 *
 * ## 分析工具
 * 使用 `scripts/analyze.py` 对 JSONL 文件生成 5 张可视化图表和文字报告：
 * ```
 * python scripts/analyze.py <dump.jsonl> <output_dir>
 * ```
 */
object MessageMonitor {

    private var initialized = false
    private var running = false

    private lateinit var appContext: Application
    private lateinit var looperHook: LooperHook
    private lateinit var queueSniffer: QueueSniffer
    private lateinit var aggregator: DataAggregator
    private lateinit var recordWriter: RecordWriter
    private lateinit var ringBuffer: RingBuffer<DispatchRecord>
    private lateinit var systemMonitor: SystemMonitor

    // 队列快照历史（用于分析脚本）
    private val snapshotHistory = mutableListOf<QueueSnapshot>()

    // 周期性队列检测
    private val mainHandler = Handler(Looper.getMainLooper())
    private var queueCheckRunnable: Runnable? = null

    // 配置（在 init 前设置）
    private var ringBufferCapacity = 200
    private var queueCheckIntervalMs = 100L
    private var stackSamplingEnabled = true

    // ---------- 公开 API ----------

    /** 初始化 SDK（在 Application.onCreate() 中调用）。 */
    fun init(app: Application) {
        if (initialized) return
        appContext = app.applicationContext as Application

        recordWriter = RecordWriter(appContext)
        ringBuffer = RingBuffer(ringBufferCapacity)
        aggregator = DataAggregator(ringBuffer, recordWriter)
        systemMonitor = SystemMonitor(appContext)
        aggregator.systemMonitor = systemMonitor
        looperHook = LooperHook(aggregator)
        queueSniffer = QueueSniffer()

        if (stackSamplingEnabled) StackSampler.init()
        initialized = true
    }

    /** 启动监控。 */
    fun start() {
        check(initialized) { "MessageMonitor not initialized — call init() first" }
        if (running) return
        running = true

        looperHook.install()
        startQueueCheck()
        registerWatchdog()
        systemMonitor.start()
    }

    /** 停止监控。 */
    fun stop() {
        if (!running) return
        running = false

        queueCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        aggregator.triggerDump("stop")
        StackSampler.shutdown()
        systemMonitor.stop()
    }

    /** 手动触发数据 dump。 */
    fun dump(reason: String) {
        aggregator.triggerDump(reason)
    }

    /** 获取输出目录路径（可 adb pull 拉取）。 */
    val outputPath: String
        get() = recordWriter.getOutputDir().absolutePath

    // ---------- 配置方法（在 init() 之前调用） ----------

    fun setRingBufferCapacity(capacity: Int) {
        if (!initialized) ringBufferCapacity = capacity
    }

    fun setQueueCheckIntervalMs(intervalMs: Long) {
        if (!initialized) queueCheckIntervalMs = intervalMs
    }

    fun setStackSamplingEnabled(enabled: Boolean) {
        if (!initialized) stackSamplingEnabled = enabled
    }

    // ---------- 内部实现 ----------

    private fun startQueueCheck() {
        queueCheckRunnable = object : Runnable {
            override fun run() {
                if (!running) return

                val snapshot = queueSniffer.takeSnapshot()

                synchronized(snapshotHistory) {
                    snapshotHistory.add(snapshot)
                    if (snapshotHistory.size > MAX_SNAPSHOTS) {
                        snapshotHistory.removeAt(0)
                    }
                }

                if (snapshot.barrierDetected) {
                    aggregator.onBarrierDetected(
                        snapshot.barrierDurationMs,
                        snapshot.pendingCount,
                        snapshot.timestamp
                    )
                }
                aggregator.checkAutoDump(
                    snapshot.pendingCount,
                    snapshot.barrierDetected,
                    synchronized(snapshotHistory) { snapshotHistory.toList() }
                )
                mainHandler.postDelayed(this, queueCheckIntervalMs)
            }
        }
        mainHandler.postDelayed(queueCheckRunnable!!, queueCheckIntervalMs)
    }

    private fun registerWatchdog() {
        val watchdogToken = 0x7F000001

        val watchdogHandler = Handler(Looper.getMainLooper()) { msg ->
            if (msg.what == watchdogToken) {
                // 5 秒内未收到探测回复 → 可能 ANR
                aggregator.triggerDump("anr_suspected")
            }
            true
        }

        val watchdogCheck = object : Runnable {
            override fun run() {
                if (!running) return
                // 探测：主线程能处理则立即 remove
                mainHandler.post { watchdogHandler.removeMessages(watchdogToken) }
                watchdogHandler.sendMessageDelayed(
                    Message.obtain(watchdogHandler, watchdogToken), 5000
                )
                mainHandler.postDelayed(this, 5000)
            }
        }
        mainHandler.postDelayed(watchdogCheck, 5000)
    }

    private const val MAX_SNAPSHOTS = 300
}
