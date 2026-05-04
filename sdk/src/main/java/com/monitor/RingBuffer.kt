package com.monitor

/**
 * 固定容量的循环缓冲区，线程安全（主线程写为主）。
 * 当缓冲区满时，自动覆盖最旧的记录。
 */
class RingBuffer<T>(private val capacity: Int) {

    @Suppress("UNCHECKED_CAST")
    private val buffer = arrayOfNulls<Any?>(capacity)
    private var head = 0
    private var size = 0

    /** 添加一条记录。 */
    @Synchronized
    fun add(item: T) {
        buffer[head] = item
        head = (head + 1) % capacity
        if (size < capacity) size++
    }

    /** 获取所有记录，按时间顺序（最旧 → 最新）。 */
    @Synchronized
    fun getAll(): List<T> {
        if (size == 0) return emptyList()
        val start = if (size < capacity) 0 else head
        return (0 until size).mapNotNull { i ->
            buffer[(start + i) % capacity] as? T
        }
    }

    /** 获取最近 N 条记录。 */
    @Synchronized
    fun getLast(n: Int): List<T> {
        if (n >= size) return getAll()
        val start = (head - n + capacity) % capacity
        return (0 until n).mapNotNull { i ->
            buffer[(start + i) % capacity] as? T
        }
    }

    @Synchronized
    fun clear() {
        for (i in buffer.indices) buffer[i] = null
        head = 0
        size = 0
    }

    @Synchronized
    fun size(): Int = size
}
