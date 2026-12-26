package com.armanmaurya.internetradio.domain.library.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PositionsTest {

    private val valid = Regex("^[0-9A-Za-z]*[1-9A-Za-z]$")

    private fun assertValid(position: String) {
        assertTrue("'$position' is not a valid position", position.length <= 100 && valid.matches(position))
    }

    @Test
    fun `between open ends gives one valid character`() {
        val position = Positions.between(null, null)
        assertValid(position)
        assertEquals(1, position.length)
    }

    @Test
    fun `between always sorts between its bounds`() {
        val random = Random(7)
        val positions = mutableListOf(Positions.between(null, null))
        repeat(2_000) {
            val at = random.nextInt(positions.size + 1)
            val before = positions.getOrNull(at - 1)
            val after = positions.getOrNull(at)
            val position = Positions.between(before, after)
            assertValid(position)
            before?.let { assertTrue("$it < $position", it < position) }
            after?.let { assertTrue("$position < $it", position < it) }
            positions.add(at, position)
        }
    }

    @Test
    fun `adding at the end keeps positions short`() {
        var last: String? = null
        repeat(2_000) {
            val next = Positions.between(last, null)
            assertValid(next)
            last?.let { assertTrue(it < next) }
            last = next
        }
        assertTrue("grew to ${last!!.length}", last!!.length <= 40)
    }

    @Test
    fun `adding at the start stays valid`() {
        var first: String? = null
        repeat(500) {
            val next = Positions.between(null, first)
            assertValid(next)
            first?.let { assertTrue(next < it) }
            first = next
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `between refuses bounds out of order`() {
        Positions.between("b", "a")
    }

    @Test
    fun `spread gives short evenly spaced positions in order`() {
        for (count in listOf(0, 1, 5, 60, 61, 500, 3_000)) {
            val positions = Positions.spread(count)
            assertEquals(count, positions.size)
            positions.forEach(::assertValid)
            assertEquals(positions.sorted(), positions)
            assertEquals(count, positions.toSet().size)
        }
        assertEquals(1, Positions.spread(60).maxOf { it.length })
        assertEquals(2, Positions.spread(3_000).maxOf { it.length })
    }

    @Test
    fun `reassigning a single move changes one station`() {
        val ids = ('a'..'f').map(Char::toString)
        val current = ids.zip(Positions.spread(ids.size)).toMap()
        val moved = listOf("a", "b", "e", "c", "d", "f")
        val changes = Positions.reassign(moved, current)
        assertEquals(setOf("e"), changes.keys)
        assertInOrder(moved, current + changes)
    }

    @Test
    fun `reassigning keeps any order valid`() {
        val random = Random(3)
        val ids = (1..40).map { "s$it" }
        var current = ids.zip(Positions.spread(ids.size)).toMap()
        repeat(200) {
            val order = current.keys.shuffled(random)
            current = current + Positions.reassign(order, current)
            assertInOrder(order, current)
        }
    }

    @Test
    fun `reassigning fixes missing and equal positions`() {
        val current = mapOf("a" to "", "b" to "V", "c" to "V", "d" to "")
        val order = listOf("a", "b", "c", "d")
        val result = current + Positions.reassign(order, current)
        assertInOrder(order, result)
    }

    private fun assertInOrder(order: List<String>, positions: Map<String, String>) {
        order.forEach { assertValid(positions.getValue(it)) }
        val sorted = order.sortedWith(compareBy<String> { positions.getValue(it) }.thenBy { it })
        assertEquals(order, sorted)
        assertEquals(order.size, order.map { positions.getValue(it) }.toSet().size)
    }
}
