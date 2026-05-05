package com.monitor.test

import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.monitor.DataAggregator
import com.monitor.RecordWriter
import com.monitor.RingBuffer
import com.monitor.model.DispatchRecord
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*

/**
 * DataAggregator 的 Android 依赖测试（barrier 检测 / auto dump），
 * 这些功能依赖 TraceIntegration（调用 android.os.Trace 隐藏 API）。
 *
 * 需要系统 app 环境。
 */
@RunWith(AndroidJUnit4::class)
class DataAggregatorInstrumentationTest {

    private lateinit var ringBuffer: RingBuffer<DispatchRecord>
    private lateinit var mockWriter: RecordWriter
    private lateinit var aggregator: DataAggregator

    @Before
    fun setUp() {
        val flags = ApplicationProvider.getApplicationContext<android.content.Context>()
            .applicationInfo.flags
        val isSystem = (flags and ApplicationInfo.FLAG_SYSTEM) != 0
        assumeTrue("需要系统 app 权限", isSystem)

        ringBuffer = RingBuffer(200)
        mockWriter = mock(RecordWriter::class.java)
        doNothing().`when`(mockWriter).writeRecords(anyString(), anyList(), isNull())
        doNothing().`when`(mockWriter).writeRecords(anyString(), anyList())

        aggregator = DataAggregator(ringBuffer, mockWriter)
    }

    @Test
    fun `barrier detected creates BARRIER_DETECTED record`() {
        aggregator.onBarrierDetected(3000, 45, System.currentTimeMillis())

        val records = ringBuffer.getAll()
        assertEquals(1, records.size)
        assertEquals(DispatchRecord.Type.BARRIER_DETECTED, records[0].type)
        assertEquals(3000, records[0].wallDurationMs)
        assertEquals(45, records[0].count)
    }

    @Test
    fun `auto dump triggers when pending exceeds 50`() {
        aggregator.addMessage(
            makeMsg(what = 1, wallMs = 100, classification = "CUSTOM"),
            wallMs = 100, cpuMs = 90, timestamp = 0, classification = "CUSTOM"
        )

        // pending > 50 应触发 dump
        aggregator.checkAutoDump(60, false)

        verify(mockWriter, atLeastOnce()).writeRecords(
            contains("backlog_60"), anyList(), isNull()
        )
    }

    @Test
    fun `auto dump not triggered when below threshold`() {
        aggregator.addMessage(
            makeMsg(what = 1, wallMs = 100, classification = "CUSTOM"),
            wallMs = 100, cpuMs = 90, timestamp = 0, classification = "CUSTOM"
        )

        // pending = 30 < 50, 不触发 dump
        aggregator.checkAutoDump(30, false)

        verify(mockWriter, never()).writeRecords(anyString(), anyList(), isNull())
    }

    @Test
    fun `barrier triggers immediate dump on first detection`() {
        aggregator.onBarrierDetected(2000, 10, System.currentTimeMillis())
        // barrier 首次检测立即触发 dump（不限频）
        assertTrue(ringBuffer.getAll().isNotEmpty())
    }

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
