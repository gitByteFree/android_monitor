package com.monitor.model

/** 消息队列快照，记录某一时刻队列中的待调度消息状态。 */
data class QueueSnapshot(
    val timestamp: Long,
    val pendingCount: Int,
    val barrierDetected: Boolean,
    val barrierDurationMs: Long,
    val firstPendingBlockedMs: Long,
    val isPolling: Boolean = true,
    val pendingMessages: List<PendingMsg> = emptyList()
) {
    data class PendingMsg(
        val target: String?,
        val what: Int,
        val when_: Long,
        val isAsync: Boolean,
        val isBarrier: Boolean,
        val hasCallback: Boolean = false
    )
}
