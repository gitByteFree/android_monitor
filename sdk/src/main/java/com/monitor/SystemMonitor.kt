package com.monitor

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import com.monitor.model.SystemSample
import java.io.File

/**
 * 系统级状态采集器，在后台线程定期采集 PSS/GC/温控/进程状态。
 * 默认采样间隔 5 秒，对主线程零影响。
 */
class SystemMonitor(context: Context) {

    private val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val pm = if (Build.VERSION.SDK_INT >= 30) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    } else null

    private val monitorThread: HandlerThread = HandlerThread("SystemMonitor").apply { start() }
    private val handler: Handler = Handler(monitorThread.looper)

    private var prevGcTimeMs: Long = 0
    private var prevGcCount: Int = 0
    private var started = false

    @Volatile
    var latestSample: SystemSample? = null
        private set

    private val sampleRunnable = object : Runnable {
        override fun run() {
            if (!started) return
            latestSample = collectSample()
            handler.postDelayed(this, sampleIntervalMs)
        }
    }

    fun start() {
        if (started) return
        started = true
        // 读取初始 GC 基线
        prevGcTimeMs = readGcStat("art.gc.gc-time")
        prevGcCount = readGcStat("art.gc.gc-count").toInt()
        handler.post(sampleRunnable)
    }

    fun stop() {
        started = false
        handler.removeCallbacks(sampleRunnable)
        monitorThread.quitSafely()
    }

    private fun collectSample(): SystemSample {
        val now = System.currentTimeMillis()

        // PSS 内存
        val pss = Debug.getPss()

        // GC 增量
        val currentGcTime = readGcStat("art.gc.gc-time")
        val currentGcCount = readGcStat("art.gc.gc-count").toInt()
        val gcDelta = currentGcTime - prevGcTimeMs
        val gcCountDelta = currentGcCount - prevGcCount
        prevGcTimeMs = currentGcTime
        prevGcCount = currentGcCount

        // 温控状态
        val thermal = readThermalHeadroom()

        // 进程优先级
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        val importance = info.importance

        return SystemSample(
            timestampMs = now,
            pssKb = pss,
            gcTimeDeltaMs = gcDelta.coerceAtLeast(0),
            gcCountDelta = gcCountDelta.coerceAtLeast(0),
            thermalHeadroom = thermal,
            importance = importance
        )
    }

    private fun readGcStat(key: String): Long {
        return Debug.getRuntimeStat(key)?.toLongOrNull() ?: 0L
    }

    private fun readThermalHeadroom(): Float {
        // API 30+：PowerManager.getThermalHeadroom()
        if (Build.VERSION.SDK_INT >= 30) {
            val headroom = pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
            return when (headroom) {
                PowerManager.THERMAL_STATUS_NONE -> 0.0f
                PowerManager.THERMAL_STATUS_LIGHT -> 0.3f
                PowerManager.THERMAL_STATUS_MODERATE -> 0.6f
                PowerManager.THERMAL_STATUS_SEVERE -> 0.9f
                PowerManager.THERMAL_STATUS_CRITICAL -> 1.0f
                else -> Float.NaN
            }
        }
        // API 29 回退：读取 thermal zone sysfs
        return readThermalFromSysfs()
    }

    private fun readThermalFromSysfs(): Float {
        val thermalDir = File("/sys/class/thermal")
        if (!thermalDir.isDirectory) return Float.NaN

        var maxTemp = 0f
        val zones = thermalDir.listFiles { f -> f.name.startsWith("thermal_zone") } ?: return Float.NaN
        for (zone in zones) {
            val typeFile = File(zone, "type")
            val tempFile = File(zone, "temp")
            if (!typeFile.isFile || !tempFile.isFile) continue

            val type = typeFile.readText().trim()
            // 关注 CPU/GPU 温控区
            if (!type.contains("cpu", ignoreCase = true) &&
                !type.contains("gpu", ignoreCase = true) &&
                !type.contains("soc", ignoreCase = true)
            ) continue

            val temp = tempFile.readText().trim().toFloatOrNull() ?: continue
            // temp 是毫摄氏度，转换为摄氏度
            val tempC = temp / 1000f
            if (tempC > maxTemp) maxTemp = tempC
        }

        // 简单映射：温度 → 节流程度（通常 >60°C 开始限频）
        return when {
            maxTemp <= 0 -> Float.NaN
            maxTemp < 50 -> 0.0f
            maxTemp < 60 -> 0.3f
            maxTemp < 70 -> 0.6f
            maxTemp < 80 -> 0.9f
            else -> 1.0f
        }
    }

    companion object {
        private const val sampleIntervalMs = 5000L
    }
}
