package com.monitor.test

import android.app.Application
import android.content.pm.ApplicationInfo
import android.util.Log
import com.monitor.MessageMonitor

class MonitorApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "初始化 ANR Monitor SDK")

        val isSystemApp = (applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

        if (!isSystemApp) {
            Log.w(TAG, "⚠ 当前不是系统 app！SDK 依赖隐藏 API 访问，非系统 app 可能无法正常工作。")
            Log.w(TAG, "请将 APK 推送到 /system/priv-app/ 或使用平台签名。")
        } else {
            Log.i(TAG, "✓ 检测到系统 app 权限")
        }

        try {
            MessageMonitor.init(this)
            MessageMonitor.start()
            Log.i(TAG, "SDK 已启动，输出目录: ${MessageMonitor.outputPath}")
        } catch (e: Exception) {
            Log.e(TAG, "SDK 初始化失败（可能需要系统 app 权限）", e)
        }
    }

    companion object {
        const val TAG = "AnrMonitorTest"

        /** 检查当前应用是否有系统 app 权限。 */
        fun isSystemApp(app: Application): Boolean =
            (app.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
    }
}
