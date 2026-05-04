package com.monitor

import android.os.Process
import java.io.RandomAccessFile

/**
 * 读取主线程 CPU 执行时间（用户态 + 内核态）。
 * 优先使用 /proc/self/task/{tid}/stat，回退到 Process.getElapsedCpuTime()。
 */
class CpuTimeReader {

    private val tid: Int = Process.myTid()
    private var useProc: Boolean = true

    init {
        try {
            readProcStat()
        } catch (_: Exception) {
            useProc = false
        }
    }

    /** @return 累计 CPU 时间（毫秒） */
    fun getCpuTimeMs(): Long {
        if (useProc) {
            try {
                val (utime, stime) = readProcStat()
                // jiffies 转毫秒：HZ 通常为 100，1 jiffy = 10ms
                return (utime + stime) * 10
            } catch (_: Exception) {}
        }
        // 回退方案：精度较低但兼容性好
        return Process.getElapsedCpuTime()
    }

    /**
     * 读取 /proc/self/task/{tid}/stat 获取 utime 和 stime（jiffies 单位）。
     * 字段 14 = utime, 字段 15 = stime。
     */
    private fun readProcStat(): Pair<Long, Long> {
        val path = "/proc/self/task/$tid/stat"
        val reader = RandomAccessFile(path, "r")
        val line = reader.readLine()
        reader.close()

        // stat 文件中第 2 个字段（进程名）可能包含空格和括号
        // 格式: pid (comm) state ... 从后往前定位
        val lastParen = line.lastIndexOf(')')
        val fields = line.substring(lastParen + 2).split(" ")
        val utime = fields[11].toLong() // 第 14 字段 = index 11 (0-based)
        val stime = fields[12].toLong() // 第 15 字段 = index 12
        return utime to stime
    }
}
