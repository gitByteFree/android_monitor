package com.monitor

import com.monitor.model.DispatchRecord

/**
 * 消息聚合器：实现 4 种聚合策略。
 *
 * 1. 多消息聚合：连续短消息累加耗时 > AGGR_THRESHOLD_MS → 合并为一条 AGGREGATED 记录
 * 2. 聚合拆分：一个长消息导致累计远超阈值 → 单独记录 SINGLE + 之前合并
 * 3. 关键消息：ACTIVITY/SERVICE/BROADCAST 等无论耗时多少都单独记录
 * 4. IDLE 场景：消息间隔 > 50ms 的等待期单独标记
 */
class DataAggregator(
    private val ringBuffer: RingBuffer<DispatchRecord>,
    private val recordWriter: RecordWriter
) {
    // 聚合缓冲区
    private val batch = mutableListOf<DispatchRecord.MsgSummary>()
    private var batchWallMs: Long = 0
    private var batchCpuMs: Long = 0
    private var batchStartMs: Long = 0
    private var batchSource: String? = null

    private var pendingSource: String? = null
    private var lastDumpTime: Long = 0

    fun setPendingSource(source: String?) { pendingSource = source }

    /** 添加一条消息并执行聚合逻辑。 */
    fun addMessage(
        msg: DispatchRecord.MsgSummary,
        wallMs: Long, cpuMs: Long,
        timestamp: Long, classification: String
    ) {
        val isKey = MessageClassifier.isKeyMessage(msg.what)

        if (isKey) {
            // 策略 3：关键消息 → 先 flush 聚合，再单独记录
            flushBatch()
            ringBuffer.add(
                makeRecord(DispatchRecord.Type.KEY_MSG, wallMs, cpuMs, 1, timestamp).apply {
                    messages = listOf(msg)
                    sourceHint = batchSource ?: pendingSource
                }
            )
            resetBatch()
            return
        }

        // 策略 2：当前消息导致累计远超阈值（> 2x）→ 拆分
        if (batch.isNotEmpty() && (batchWallMs + wallMs > AGGR_THRESHOLD_MS * 2)) {
            flushBatch()
            ringBuffer.add(
                makeRecord(DispatchRecord.Type.SINGLE, wallMs, cpuMs, 1, timestamp).apply {
                    messages = listOf(msg)
                    sourceHint = pendingSource
                }
            )
            resetBatch()
            return
        }

        // 正常累加
        if (batch.isEmpty()) {
            batchStartMs = timestamp
            batchSource = pendingSource
        }
        batch += msg
        batchWallMs += wallMs
        batchCpuMs += cpuMs

        // 策略 1：聚合超过阈值 → flush
        if (batchWallMs >= AGGR_THRESHOLD_MS) {
            flushBatch()
            resetBatch()
        }
    }

    /** IDLE 场景：消息间等待超过 50ms。 */
    fun onIdle(idleDurationMs: Long, timestamp: Long) {
        flushBatch()
        ringBuffer.add(
            makeRecord(DispatchRecord.Type.IDLE, idleDurationMs, 0, 0, timestamp)
                .apply { messages = emptyList() }
        )
        resetBatch()
    }

    /** 记录 barrier 检测事件。 */
    fun onBarrierDetected(barrierDurationMs: Long, pendingCount: Int, timestamp: Long) {
        ringBuffer.add(
            makeRecord(DispatchRecord.Type.BARRIER_DETECTED, barrierDurationMs, 0, pendingCount, timestamp)
                .apply { messages = emptyList() }
        )
        // barrier 检测到立即触发 dump（5s 频率限制）
        val now = System.currentTimeMillis()
        if (now - lastDumpTime > 5000) {
            triggerDump("barrier_detected")
            lastDumpTime = now
        }
    }

    private fun flushBatch() {
        if (batch.isEmpty()) return
        val recordType = if (batch.size == 1 && batchWallMs >= AGGR_THRESHOLD_MS) {
            DispatchRecord.Type.SINGLE
        } else {
            DispatchRecord.Type.AGGREGATED
        }
        ringBuffer.add(
            makeRecord(recordType, batchWallMs, batchCpuMs, batch.size, batchStartMs).apply {
                messages = batch.toList()
                sourceHint = batchSource
            }
        )
    }

    private fun makeRecord(
        type: DispatchRecord.Type,
        wallMs: Long, cpuMs: Long,
        count: Int, timestamp: Long
    ) = DispatchRecord(type, wallMs, cpuMs, count, timestamp)

    private fun resetBatch() {
        batch.clear()
        batchWallMs = 0; batchCpuMs = 0; batchStartMs = 0; batchSource = null
    }

    /** 强制将当前 buffer 写入文件。 */
    fun triggerDump(reason: String) {
        flushBatch()
        resetBatch()

        val records = ringBuffer.getAll()
        if (records.isNotEmpty()) {
            recordWriter.writeRecords(reason, records)
        }
    }

    /** 检查是否需要自动 dump（如积压超过阈值）。 */
    fun checkAutoDump(pendingCount: Int, barrierDetected: Boolean) {
        if (barrierDetected || pendingCount > 50) {
            val now = System.currentTimeMillis()
            if (now - lastDumpTime > 5000) {
                triggerDump(if (barrierDetected) "barrier" else "backlog_$pendingCount")
                lastDumpTime = now
            }
        }
    }

    companion object {
        private const val AGGR_THRESHOLD_MS = 300L
    }
}
