package com.armanmaurya.internetradio.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Android drops an app's notification updates when they come too fast, and then they stay as they were. */
class NotificationTurnsTest {

    private val turns = NotificationTurns()

    /** Which notification was updated when, while [contents] says what each one should show at that time. */
    private fun run(durationMs: Long, contents: (Long) -> Map<Int, Any>): List<Pair<Long, Int>> =
        (0L..durationMs step NotificationTurns.TURN_MS).mapNotNull { now -> turns.next(contents(now), now)?.let { now to it } }

    @Test
    fun `however many stations record, updates stay under Android's limit and nobody is left out`() {
        for (count in 1..12) {
            turns.clear()
            // The size changes all the time
            val updates = run(60_000) { now -> (1..count).associateWith { now } }

            updates.forEach { (start, _) ->
                assertTrue("$count stations", updates.count { it.first in start until start + 990 } <= 3)
            }
            for (id in 1..count) {
                val longestWait = updates.filter { it.second == id }.zipWithNext { a, b -> b.first - a.first }.max()
                assertTrue("station $id of $count waited $longestWait ms", longestWait <= maxOf(1_010, count * 340))
            }
        }
    }

    @Test
    fun `one recording is updated once a second`() {
        assertEquals(60, run(59_999) { now -> mapOf(1 to now) }.size)
    }

    @Test
    fun `what hasn't changed is only repeated now and then, in case Android dropped it`() {
        assertEquals(listOf(1, 1, 1, 1), run(30_500) { mapOf(1 to "Recording 4 stations") }.map { it.second })
    }

    @Test
    fun `a new recording goes first, and one that comes back is new again`() {
        run(5_000) { now -> mapOf(1 to now, 2 to now) }

        assertEquals(3, turns.next(mapOf(1 to "a", 2 to "a", 3 to "a"), 5_100))
        turns.next(mapOf(1 to "b", 2 to "b"), 5_200)
        assertEquals(3, turns.next(mapOf(1 to "b", 2 to "b", 3 to "a"), 5_300))
    }
}
