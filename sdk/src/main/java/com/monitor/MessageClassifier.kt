package com.monitor

import android.os.Handler
import java.util.regex.Pattern

/**
 * 消息分类器：根据 Handler 类名、what 值、Callback 类型判断消息类别。
 */
object MessageClassifier {

    // ActivityThread.H 中关键消息的 what 值（参考 android.app.ActivityThread 源码）
    private const val LAUNCH_ACTIVITY = 100
    private const val PAUSE_ACTIVITY = 101
    private const val PAUSE_ACTIVITY_FINISHING = 102
    private const val STOP_ACTIVITY_SHOW = 103
    private const val STOP_ACTIVITY_HIDE = 104
    private const val RESUME_ACTIVITY = 107
    private const val DESTROY_ACTIVITY = 109
    private const val NEW_INTENT = 112
    private const val RELAUNCH_ACTIVITY = 126
    private const val EXECUTE_TRANSACTION = 159

    private const val RECEIVER = 113
    private const val CREATE_SERVICE = 114
    private const val SERVICE_ARGS = 115
    private const val STOP_SERVICE = 116
    private const val BIND_SERVICE = 121
    private const val UNBIND_SERVICE = 122

    private const val BIND_APPLICATION = 110
    private const val INSTALL_PROVIDER = 145

    private val VSYNC_PATTERN = Pattern.compile(
        "TraversalRunnable|Choreographer\$FrameDisplayEventReceiver|ViewRootImpl\$"
    )
    private val INPUT_PATTERN = Pattern.compile(
        "ViewRootImpl\$.*Input|InputEventReceiver"
    )

    /** 根据 Handler 类名和 Message.what 返回分类标签。 */
    fun classify(target: Handler?, what: Int, callback: Runnable?): String {
        // Barrier 消息检测
        if (target == null) return "BARRIER"

        val targetName = target.javaClass.name

        // IdleHandler
        if (targetName.contains("IdleHandler")) return "IDLE"

        // ActivityThread.H（系统四大组件消息）
        if (targetName.contains("ActivityThread\$H")) {
            return when (what) {
                RECEIVER -> "BROADCAST"
                CREATE_SERVICE, SERVICE_ARGS, STOP_SERVICE, BIND_SERVICE, UNBIND_SERVICE -> "SERVICE"
                in LAUNCH_ACTIVITY..RELAUNCH_ACTIVITY, NEW_INTENT, EXECUTE_TRANSACTION -> "ACTIVITY"
                BIND_APPLICATION -> "APP_START"
                INSTALL_PROVIDER -> "PROVIDER"
                else -> "SYSTEM_H"
            }
        }

        // ViewRootImpl / Choreographer
        if (VSYNC_PATTERN.matcher(targetName).find()
            || (callback != null && VSYNC_PATTERN.matcher(callback.javaClass.name).find())
        ) return "VSYNC"

        // Input 事件
        if (INPUT_PATTERN.matcher(targetName).find()
            || (callback != null && INPUT_PATTERN.matcher(callback.javaClass.name).find())
        ) return "INPUT"

        return "CUSTOM"
    }

    /** 判断给定 what 是否为关键系统组件消息。 */
    fun isKeyMessage(what: Int): Boolean {
        return what == RECEIVER || what == CREATE_SERVICE || what == SERVICE_ARGS
                || what == STOP_SERVICE
                || what in LAUNCH_ACTIVITY..DESTROY_ACTIVITY
                || what == NEW_INTENT || what == RELAUNCH_ACTIVITY
                || what == BIND_APPLICATION || what == INSTALL_PROVIDER
                || what == EXECUTE_TRANSACTION
    }

    /** 根据 Handler 类名（字符串）和 what 分类（用于 Printer 解析场景）。 */
    fun classifyByTargetName(targetName: String, what: Int): String {
        if (targetName.contains("ActivityThread\$H") || targetName.contains(".H")) {
            return when (what) {
                113 -> "BROADCAST"
                in listOf(114, 115, 116, 121, 122) -> "SERVICE"
                in 100..109, 112, 126, 159 -> "ACTIVITY"
                110 -> "APP_START"
                145 -> "PROVIDER"
                else -> "SYSTEM_H"
            }
        }
        if (targetName.contains("ViewRootImpl") || targetName.contains("Choreographer")
            || targetName.contains("TraversalRunnable")
        ) return "VSYNC"
        if (targetName.contains("Input")) return "INPUT"
        return "CUSTOM"
    }
}
