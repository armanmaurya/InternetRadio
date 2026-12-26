package com.armanmaurya.internetradio.service

/**
 * Lets notifications take turns. Android drops an app's updates once they come faster than about 5 a
 * second, and updates sent together count as faster still, so only one is sent every [TURN_MS].
 */
internal class NotificationTurns {

    private class Shown(val content: Any, val atMs: Long)

    /** What each notification shows, the one updated longest ago first. */
    private val shown = LinkedHashMap<Int, Shown>()

    /** The notification to update now, given what each should show, or null when none needs it. */
    fun next(contents: Map<Int, Any>, nowMs: Long): Int? {
        shown.keys.retainAll(contents.keys)
        val id = contents.keys.firstOrNull { it !in shown }
            ?: shown.entries.firstOrNull { (id, last) ->
                val age = nowMs - last.atMs
                age >= if (last.content == contents[id]) REPEAT_MS else UPDATE_MS
            }?.key
            ?: return null
        shown.remove(id)
        shown[id] = Shown(contents.getValue(id), nowMs)
        return id
    }

    fun clear() = shown.clear()

    companion object {
        /** A third of a second, so up to three notifications are each updated every second. */
        const val TURN_MS = 335L
        private const val UPDATE_MS = 1_000L

        /** Even what hasn't changed is sent again now and then, in case Android dropped it. */
        private const val REPEAT_MS = 10_000L
    }
}
