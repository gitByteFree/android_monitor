package com.monitor

import android.content.Context
import android.os.AsyncTask
import com.monitor.model.DispatchRecord
import com.monitor.model.QueueSnapshot
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 将监控数据写入 JSONL 文件（每行一条 JSON）。
 * 写入操作在子线程执行，避免阻塞主线程。
 */
class RecordWriter(context: Context) {

    private val outputDir: File =
        File(context.filesDir, "message_monitor").also { it.mkdirs() }
    private val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    /** 将调度记录写入文件。 */
    fun writeRecords(reason: String, records: List<DispatchRecord>) {
        writeRecords(reason, records, null)
    }

    fun writeRecords(
        reason: String,
        records: List<DispatchRecord>,
        snapshots: List<QueueSnapshot>?
    ) {
        if (records.isEmpty()) return
        val filename = "dump_${reason}_${dateFormat.format(Date())}.jsonl"
        val outFile = File(outputDir, filename)

        AsyncTask.THREAD_POOL_EXECUTOR.execute {
            writeToFile(outFile, records, snapshots)
        }
    }

    private fun writeToFile(
        file: File,
        records: List<DispatchRecord>,
        snapshots: List<QueueSnapshot>?
    ) {
        try {
            BufferedWriter(FileWriter(file)).use { writer ->
                // 头部元信息
                val meta = JSONObject().apply {
                    put("type", "meta")
                    put("version", 1)
                    put("timestamp", System.currentTimeMillis())
                    put("recordCount", records.size)
                }
                writer.write(meta.toString())
                writer.newLine()

                // 快照数据
                snapshots?.forEach { snap ->
                    writer.write(snapshotToJson(snap).toString())
                    writer.newLine()
                }

                // 调度记录
                records.forEach { r ->
                    writer.write(recordToJson(r).toString())
                    writer.newLine()
                }
                writer.flush()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun recordToJson(r: DispatchRecord): JSONObject = JSONObject().apply {
        put("type", "record")
        put("recordType", r.type.name)
        put("wallDurationMs", r.wallDurationMs)
        put("cpuDurationMs", r.cpuDurationMs)
        put("count", r.count)
        put("timestamp", r.timestamp)
        r.sourceHint?.let { put("sourceHint", it) }
        r.systemSample?.let { s ->
            put("systemSample", JSONObject().apply {
                put("timestampMs", s.timestampMs)
                put("pssKb", s.pssKb)
                put("gcTimeDeltaMs", s.gcTimeDeltaMs)
                put("gcCountDelta", s.gcCountDelta)
                put("thermalHeadroom", s.thermalHeadroom.toDouble())
                put("importance", s.importance)
            })
        }

        if (r.messages.isNotEmpty()) {
            put("messages", JSONArray().apply {
                r.messages.forEach { m ->
                    put(JSONObject().apply {
                        put("target", m.target ?: "null")
                        put("what", m.what)
                        put("callback", m.callback ?: "")
                        put("wallMs", m.wallMs)
                        put("classification", m.classification)
                    })
                }
            })
        }
    }

    private fun snapshotToJson(snap: QueueSnapshot): JSONObject = JSONObject().apply {
        put("type", "snapshot")
        put("timestamp", snap.timestamp)
        put("pendingCount", snap.pendingCount)
        put("barrierDetected", snap.barrierDetected)
        put("barrierDurationMs", snap.barrierDurationMs)
        put("firstPendingBlockedMs", snap.firstPendingBlockedMs)
        put("isPolling", snap.isPolling)

        if (snap.pendingMessages.isNotEmpty()) {
            put("pendingMessages", JSONArray().apply {
                snap.pendingMessages.forEach { pm ->
                    put(JSONObject().apply {
                        put("target", pm.target ?: "null")
                        put("what", pm.what)
                        put("when", pm.when_)
                        put("isAsync", pm.isAsync)
                        put("isBarrier", pm.isBarrier)
                        put("hasCallback", pm.hasCallback)
                    })
                }
            })
        }
    }

    fun getOutputDir(): File = outputDir

    fun listDumpFiles(): Array<File> =
        outputDir.listFiles { _, name ->
            name.startsWith("dump_") && name.endsWith(".jsonl")
        } ?: emptyArray()
}
