package com.monitor.test

import com.monitor.DataAggregator
import com.monitor.RecordWriter
import com.monitor.RingBuffer
import com.monitor.model.DispatchRecord
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.*
import org.mockito.ArgumentMatchers.anyList
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.isNull

class DataAggregatorTest {

    private lateinit var ringBuffer: RingBuffer<DispatchRecord>
    private lateinit var mockWriter: RecordWriter
    private lateinit var aggregator: DataAggregator

    @Before
    fun setUp() {
        ringBuffer = RingBuffer(200)
        mockWriter = mock(RecordWriter::class.java)
        // stub writeRecords to do nothing
        doNothing().`when`(mockWriter).writeRecords(anyString(), anyList(), isNull())
        doNothing().`when`(mockWriter).writeRecords(anyString(), anyList())

        aggregator = DataAggregator(ringBuffer, mockWriter)
    }

    // ---- 策略 1：多消息聚合 ----

    @Test
    fun `short messages aggregate when total reaches threshold`() {
        for (i in 0 until 4) {
            aggregator.addMessage(
                makeMsg(what = i + 1, wallMs = 80, classification = "CUSTOM"),
                wallMs = 80, cpuMs = 70, timestamp = (i * 10).toLong(), classification = "CUSTOM"
            )
        }
        // 4 * 80 = 320ms > 300ms threshold → flushed as AGGREGATED
        aggregator.triggerDump("test")

        verify(mockWriter).writeRecords(eq("test"), anyList(), isNull())
        val records = ringBuffer.getAll()
        assertEquals(1, records.size)
        assertEquals(DispatchRecord.Type.AGGREGATED, records[0].type)
        assertEquals(4, records[0].count)
    }

    @Test
    fun `messages below threshold stay in batch`() {
        aggregator.addMessage(
            makeMsg(what = 1, wallMs = 50, classification = "CUSTOM"),
            wallMs = 50, cpuMs = 40, timestamp = 0, classification = "CUSTOM"
        )
        aggregator.addMessage(
            makeMsg(what = 2, wallMs = 60, classification = "CUSTOM"),
            wallMs = 60, cpuMs = 50, timestamp = 10, classification = "CUSTOM"
        )
        // 110ms < 300ms, not flushed yet
        aggregator.triggerDump("test")

        val records = ringBuffer.getAll()
        assertEquals(1, records.size)
        assertEquals(2, records[0].count)
        assertEquals(110, records[0].wallDurationMs)
    }

    // ---- 策略 2：聚合拆分 ----

    @Test
    fun `long message exceeding 2x threshold splits from batch`() {
        // 先累积 250ms 的短消息
        for (i in 0 until 5) {
            aggregator.addMessage(
                makeMsg(what = i + 1, wallMs = 50, classification = "CUSTOM"),
                wallMs = 50, cpuMs = 40, timestamp = (i * 10).toLong(), classification = "CUSTOM"
            )
        }

        // 当前消息导致总耗时远超 2x 阈值 (250 + 400 = 650 > 600)
        // wallMs 需 ≤ 500 避免触发 onSlowMessageDetected（涉及 Android API）
        aggregator.addMessage(
            makeMsg(what = 10, wallMs = 400, classification = "CUSTOM"),
            wallMs = 400, cpuMs = 300, timestamp = 100, classification = "CUSTOM"
        )

        aggregator.triggerDump("test")

        val records = ringBuffer.getAll()
        // 应该有一条 AGGREGATED（5条短消息）和一条 SINGLE（400ms 长消息）
        assertEquals(2, records.size)
        val recordTypes = records.map { it.type }
        assertTrue(recordTypes.contains(DispatchRecord.Type.AGGREGATED))
        assertTrue(recordTypes.contains(DispatchRecord.Type.SINGLE))
    }

    // ---- 策略 3：关键消息 ----

    @Test
    fun `key message is recorded separately regardless of duration`() {
        // LAUNCH_ACTIVITY = 100, 即使很短也会单独记录
        aggregator.addMessage(
            makeMsg(what = 100, wallMs = 30, classification = "ACTIVITY"),
            wallMs = 30, cpuMs = 25, timestamp = 0, classification = "ACTIVITY"
        )

        aggregator.triggerDump("test")

        val records = ringBuffer.getAll()
        assertEquals(1, records.size)
        assertEquals(DispatchRecord.Type.KEY_MSG, records[0].type)
        assertEquals("ACTIVITY", records[0].messages[0].classification)
    }

    @Test
    fun `key message flushes preceding batch first`() {
        // 先累积一些普通消息
        for (i in 0 until 3) {
            aggregator.addMessage(
                makeMsg(what = i + 1, wallMs = 80, classification = "CUSTOM"),
                wallMs = 80, cpuMs = 70, timestamp = (i * 10).toLong(), classification = "CUSTOM"
            )
        }

        // 再发一条关键消息
        aggregator.addMessage(
            makeMsg(what = 113, wallMs = 50, classification = "BROADCAST"),  // RECEIVER
            wallMs = 50, cpuMs = 40, timestamp = 100, classification = "BROADCAST"
        )

        aggregator.triggerDump("test")

        val records = ringBuffer.getAll()
        assertEquals(2, records.size)
        assertEquals(DispatchRecord.Type.AGGREGATED, records[0].type)
        assertEquals(DispatchRecord.Type.KEY_MSG, records[1].type)
    }

    @Test
    fun `SERVICE args is key message`() {
        aggregator.addMessage(
            makeMsg(what = 115, wallMs = 100, classification = "SERVICE"),  // SERVICE_ARGS
            wallMs = 100, cpuMs = 80, timestamp = 0, classification = "SERVICE"
        )

        aggregator.triggerDump("test")

        val records = ringBuffer.getAll()
        assertEquals(DispatchRecord.Type.KEY_MSG, records[0].type)
        assertEquals("SERVICE", records[0].messages[0].classification)
    }

    // ---- 策略 4：IDLE 检测 ----

    @Test
    fun `idle gap creates IDLE record and flushes batch`() {
        aggregator.addMessage(
            makeMsg(what = 1, wallMs = 100, classification = "CUSTOM"),
            wallMs = 100, cpuMs = 90, timestamp = 0, classification = "CUSTOM"
        )

        // 空闲间隔 > 50ms
        aggregator.onIdle(80, 120)

        aggregator.triggerDump("test")

        val records = ringBuffer.getAll()
        val types = records.map { it.type }
        assertTrue(types.contains(DispatchRecord.Type.IDLE))
    }

    // ---- 辅助方法 ----

    private fun makeMsg(
        target: String = "com.example.Handler",
        what: Int,
        wallMs: Long,
        classification: String
    ): DispatchRecord.MsgSummary {
        return DispatchRecord.MsgSummary(
            target = target,
            what = what,
            callback = null,
            wallMs = wallMs,
            classification = classification
        )
    }
}
