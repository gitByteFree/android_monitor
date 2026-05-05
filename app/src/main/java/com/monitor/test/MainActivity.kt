package com.monitor.test

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.monitor.MessageMonitor

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(createLayout())

        val sysInfo = if (MonitorApp.isSystemApp(application))
            "✓ 系统 app 模式" else "⚠ 非系统 app（部分功能不可用）"

        updateStatus("$sysInfo\n输出目录: ${MessageMonitor.outputPath}")
        Log.i(MonitorApp.TAG, "MainActivity 已创建，输出: ${MessageMonitor.outputPath}")
    }

    private fun createLayout(): View {
        val scrollView = ScrollView(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        // 标题
        root.addView(TextView(this).apply {
            text = "ANR Monitor SDK 测试"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 8)
        })

        root.addView(TextView(this).apply {
            text = "点击按钮触发不同 ANR 场景，监控 SDK 将记录数据到 JSONL 文件。"
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 20)
        })

        // 按钮区域
        root.addView(makeButton("1. 触发消息积压", "向主线程 post 300 条延迟消息，队列积压 > 50 条自动 dump") {
            AnrScenario.triggerMessageBacklog { updateStatus(it) }
        })

        root.addView(makeButton("2. 触发慢消息 (10s)", "主线程阻塞 10 秒，测试慢消息检测和堆栈采样") {
            AnrScenario.triggerSlowMessage { updateStatus(it) }
        })

        root.addView(makeButton("3. 触发屏障假死", "设置同步屏障 15s 不取消，模拟 View 绘制卡死") {
            AnrScenario.triggerBarrierDeadlock { updateStatus(it) }
        })

        root.addView(makeButton("4. 触发锁竞争", "后台线程持锁，主线程等待获取，测试 BLOCKED 检测") {
            AnrScenario.triggerLockContention { updateStatus(it) }
        })

        root.addView(makeButton("5. 手动 Dump", "立即导出当前缓冲区数据") {
            AnrScenario.manualDump { updateStatus(it) }
        })

        // 状态区域
        root.addView(TextView(this).apply {
            text = "\n--- 状态输出 ---"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 20, 0, 8)
        })

        statusText = TextView(this).apply {
            textSize = 12f
            setTypeface(null, Typeface.MONOSPACE)
            setBackgroundColor(0xFFF5F5F5.toInt())
            setPadding(16, 16, 16, 16)
            minLines = 4
        }
        root.addView(statusText)

        scrollView.addView(root)
        return scrollView
    }

    private fun makeButton(
        title: String,
        desc: String,
        action: () -> Unit
    ): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 12)
        }

        val btn = Button(this).apply {
            text = title
            textSize = 14f
            setOnClickListener {
                updateStatus(">>> $title")
                try {
                    action()
                } catch (e: Exception) {
                    updateStatus("错误: ${e.message}")
                    Log.e(MonitorApp.TAG, "场景执行失败", e)
                }
            }
        }
        container.addView(btn)

        container.addView(TextView(this).apply {
            text = desc
            textSize = 11f
            setPadding(8, 4, 8, 0)
        })

        return container
    }

    private fun updateStatus(msg: String) {
        mainHandler.post {
            val current = statusText.text.toString()
            statusText.text = "$msg\n$current".take(2000)
        }
    }
}
