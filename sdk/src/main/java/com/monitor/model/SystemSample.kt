package com.monitor.model

/**
 * 系统级状态采样，在慢消息或定期间隔时采集，用于关联诊断。
 * 所有值均为采样时刻的快照值。
 */
data class SystemSample(
    val timestampMs: Long,
    val pssKb: Long = 0,
    val gcTimeDeltaMs: Long = 0,
    val gcCountDelta: Int = 0,
    val thermalHeadroom: Float = Float.NaN,
    val importance: Int = 0
)
