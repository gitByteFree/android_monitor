package com.monitor.model

/** 消息调度记录，聚合后的一条记录。 */
data class DispatchRecord(
    val type: Type,
    val wallDurationMs: Long,
    val cpuDurationMs: Long,
    val count: Int,
    val timestamp: Long,
    var sourceHint: String? = null,
    var messages: List<MsgSummary> = emptyList(),
    var systemSample: SystemSample? = null
) {
    enum class Type {
        /** 多消息聚合 */
        AGGREGATED,
        /** 单次慢消息（聚合拆分出来） */
        SINGLE,
        /** 关键消息（Activity/Service/Broadcast/Provider） */
        KEY_MSG,
        /** IDLE 等待 */
        IDLE,
        /** 检测到 Barrier 消息 */
        BARRIER_DETECTED,
        /** 锁竞争 */
        CONTENTION,
        /** Binder 线程池繁忙 */
        BINDER_BUSY
    }

    data class MsgSummary(
        val target: String?,
        val what: Int,
        val callback: String?,
        val wallMs: Long,
        val classification: String
    )
}
