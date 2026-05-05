package com.monitor.test

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.monitor.MessageMonitor
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * SDK 生命周期测试。
 *
 * 前提：测试必须运行在系统 app 环境中（/system/priv-app/ 或平台签名），
 * 因为 SDK 依赖隐藏 API 访问。
 */
@RunWith(AndroidJUnit4::class)
class SdkLifecycleTest {

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
    }

    // ---- 前置检查 ----

    @Test
    fun `is system app`() {
        val flags = appContext.applicationInfo.flags
        val isSystem = (flags and ApplicationInfo.FLAG_SYSTEM) != 0
        assumeTrue(
            "此测试需要系统 app 权限，请将 APK 推送到 /system/priv-app/",
            isSystem
        )
    }

    // ---- SDK 状态 ----

    @Test
    fun `SDK output path is accessible`() {
        val path = MessageMonitor.outputPath
        assertNotNull(path)
        assertTrue("输出目录应为有效路径", path.isNotEmpty())
        val dir = File(path)
        if (!dir.exists()) {
            // SDK 可能未执行 dump 因此目录尚未创建
            assertTrue("目录路径应以 message_monitor 结尾",
                path.endsWith("message_monitor"))
        }
    }

    // ---- 手动 Dump ----

    @Test
    fun `manual dump creates JSONL file`() {
        val dir = File(MessageMonitor.outputPath)
        val beforeCount = if (dir.exists()) {
            dir.listFiles { f -> f.name.startsWith("dump_manual_") }?.size ?: 0
        } else 0

        MessageMonitor.dump("manual")

        // 等待异步写入完成
        Thread.sleep(500)

        val afterFiles = if (dir.exists()) {
            dir.listFiles { f -> f.name.startsWith("dump_manual_") } ?: emptyArray()
        } else emptyArray()

        assertTrue("手动 dump 应生成文件", afterFiles.size > beforeCount)

        // 验证文件内容
        val dumpFile = afterFiles.last()
        val content = dumpFile.readText()
        assertTrue("dump 文件应包含 meta 记录", content.contains("\"type\":\"meta\""))
    }

    // ---- 重复启动保护 ----

    @Test
    fun `stop and restart does not crash`() {
        // SDK 已在 MonitorApp 中启动，停止再重新启动不应崩溃
        MessageMonitor.stop()
        Thread.sleep(100)

        // 重新 init 应该被忽略（already initialized）
        // start 应该能重新启动
        MessageMonitor.start()
        Thread.sleep(200)

        // 验证仍然可以 dump
        MessageMonitor.dump("restart_test")
        Thread.sleep(300)
        // 不崩溃即为通过

        val dir = File(MessageMonitor.outputPath)
        val restartFiles = dir.listFiles { f -> f.name.startsWith("dump_restart_test_") }
        assertNotNull("restart 后 dump 应生成文件", restartFiles)
        assertTrue("restart 后 dump 文件数量 > 0", restartFiles!!.isNotEmpty())
    }

    // ---- Dump 文件可解析 ----

    @Test
    fun `dump file contains valid JSONL`() {
        MessageMonitor.dump("valid_test")
        Thread.sleep(500)

        val dir = File(MessageMonitor.outputPath)
        val files = dir.listFiles { f -> f.name.startsWith("dump_valid_test_") }
        assertNotNull("应生成 dump 文件", files)
        assertTrue("应有至少一个文件", files!!.isNotEmpty())

        val file = files.last()
        val lines = file.readLines().filter { it.isNotBlank() }

        // 第一行应为 meta
        val firstLine = lines.first()
        assertTrue("第一行应为 meta", firstLine.contains("\"type\":\"meta\""))
        assertTrue("meta 应包含 version", firstLine.contains("\"version\""))
    }
}
