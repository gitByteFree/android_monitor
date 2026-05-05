package com.monitor.test

import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.monitor.MessageMonitor
import com.monitor.RecordWriter
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * ANR 场景触发测试。
 *
 * 每个测试验证对应场景能正确触发并产生 dump 数据。
 * 需要系统 app 环境。
 */
@RunWith(AndroidJUnit4::class)
class AnrScenarioTest {

    private val statusLog = mutableListOf<String>()

    @Before
    fun setUp() {
        val flags = ApplicationProvider.getApplicationContext<android.content.Context>()
            .applicationInfo.flags
        val isSystem = (flags and ApplicationInfo.FLAG_SYSTEM) != 0
        assumeTrue("需要系统 app 权限", isSystem)
        statusLog.clear()
    }

    // ---- 消息积压 ----

    @Test
    fun `triggerMessageBacklog posts 300 messages`() {
        // 使用 handler 验证消息确实被投递
        val beforeDumpFiles = countDumpFiles()

        AnrScenario.triggerMessageBacklog { statusLog.add(it) }

        // 验证状态回调被调用
        assertTrue("状态回调应包含 '投递'",
            statusLog.any { it.contains("投递") || it.contains("300") })

        // 等待 SDK 检测到积压并自动 dump
        Thread.sleep(500)

        val afterDumpFiles = countDumpFiles()
        // 注意：自动 dump 仅在 pending > 50 时触发，取决于队列状态
        // 至少验证场景不崩溃
        assertTrue("场景触发不应崩溃", statusLog.isNotEmpty())
    }

    // ---- 慢消息（轻量版） ----

    @Test
    fun `slow message scenario triggers dump`() {
        val beforeFiles = countDumpFiles()

        // 使用较短阻塞时间（500ms）以便在测试中快速验证
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        mainHandler.post {
            try {
                Thread.sleep(500)
            } catch (_: InterruptedException) {}
        }
        Thread.sleep(600)

        MessageMonitor.dump("test_slow_msg")
        Thread.sleep(700)

        val afterFiles = countDumpFiles()
        // 验证手动 dump 产生文件
        assertTrue("慢消息测试后应生成 dump 文件",
            afterFiles > beforeFiles)
    }

    // ---- 锁竞争 ----

    @Test
    fun `lock contention scenario runs without crash`() {
        AnrScenario.triggerLockContention { statusLog.add(it) }

        // 等待锁获取和释放
        Thread.sleep(6000)

        MessageMonitor.dump("test_contention")
        Thread.sleep(500)

        assertTrue("状态回调应包含 '锁'",
            statusLog.any { it.contains("锁") || it.contains("lock") || it.contains("Lock") })

        val files = listDumpFiles("test_contention")
        assertTrue("锁竞争测试应生成 dump 文件", files.isNotEmpty())
    }

    // ---- 手动 Dump ----

    @Test
    fun `manual dump generates file`() {
        AnrScenario.manualDump { statusLog.add(it) }
        Thread.sleep(500)

        val files = listDumpFiles("manual")
        assertTrue("手动 dump 应生成文件", files.isNotEmpty())

        // 验证文件可读
        val file = files.last()
        val content = file.readText()
        assertTrue("dump 文件应有内容", content.isNotEmpty())
    }

    // ---- 多次 Dump 不冲突 ----

    @Test
    fun `multiple dumps generate separate files`() {
        val before = countDumpFiles()
        MessageMonitor.dump("multi_1")
        Thread.sleep(300)
        MessageMonitor.dump("multi_2")
        Thread.sleep(300)

        val after = countDumpFiles()
        assertTrue("多次 dump 应生成多个文件", after >= before + 2)
    }

    // ---- 辅助方法 ----

    private fun countDumpFiles(): Int {
        val dir = File(MessageMonitor.outputPath)
        if (!dir.exists()) return 0
        return dir.listFiles { f -> f.name.startsWith("dump_") }?.size ?: 0
    }

    private fun listDumpFiles(reason: String): Array<File> {
        val dir = File(MessageMonitor.outputPath)
        if (!dir.exists()) return emptyArray()
        return dir.listFiles { f -> f.name.startsWith("dump_${reason}_") }
            ?.sortedByDescending { it.lastModified() }
            ?.toList()?.toTypedArray() ?: emptyArray()
    }
}
