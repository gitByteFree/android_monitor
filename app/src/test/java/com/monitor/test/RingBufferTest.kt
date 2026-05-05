package com.monitor.test

import com.monitor.RingBuffer
import org.junit.Assert.*
import org.junit.Test

class RingBufferTest {

    @Test
    fun `add and getAll return items in order`() {
        val buffer = RingBuffer<Int>(10)
        buffer.add(1)
        buffer.add(2)
        buffer.add(3)

        assertEquals(listOf(1, 2, 3), buffer.getAll())
        assertEquals(3, buffer.size())
    }

    @Test
    fun `overflow drops oldest items`() {
        val buffer = RingBuffer<Int>(3)
        buffer.add(1)
        buffer.add(2)
        buffer.add(3)
        buffer.add(4)  // 应覆盖 1
        buffer.add(5)  // 应覆盖 2

        assertEquals(listOf(3, 4, 5), buffer.getAll())
        assertEquals(3, buffer.size())
    }

    @Test
    fun `getLast returns most recent N items`() {
        val buffer = RingBuffer<Int>(10)
        for (i in 0 until 7) {
            buffer.add(i)
        }
        assertEquals(listOf(5, 6), buffer.getLast(2))
    }

    @Test
    fun `getLast with n larger than size returns all`() {
        val buffer = RingBuffer<Int>(10)
        buffer.add(1)
        buffer.add(2)

        assertEquals(listOf(1, 2), buffer.getLast(5))
    }

    @Test
    fun `empty buffer returns empty list`() {
        val buffer = RingBuffer<String>(5)
        assertTrue(buffer.getAll().isEmpty())
        assertEquals(0, buffer.size())
        assertTrue(buffer.getLast(3).isEmpty())
    }

    @Test
    fun `clear empties buffer`() {
        val buffer = RingBuffer<Int>(5)
        buffer.add(1)
        buffer.add(2)
        buffer.clear()

        assertEquals(0, buffer.size())
        assertTrue(buffer.getAll().isEmpty())
    }

    @Test
    fun `large capacity buffer`() {
        val buffer = RingBuffer<Int>(200)
        for (i in 0 until 500) {
            buffer.add(i)
        }
        assertEquals(200, buffer.size())
        assertEquals(300, buffer.getAll().first())
        assertEquals(499, buffer.getAll().last())
    }

    @Test
    fun `single item buffer`() {
        val buffer = RingBuffer<String>(1)
        buffer.add("a")
        buffer.add("b")
        assertEquals(1, buffer.size())
        assertEquals(listOf("b"), buffer.getAll())
    }
}
