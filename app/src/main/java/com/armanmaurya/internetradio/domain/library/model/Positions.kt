package com.armanmaurya.internetradio.domain.library.model

/**
 * A station's place in the library's custom order, as text the sync server also uses: made of
 * `0-9A-Za-z`, compared byte by byte, at most 100 characters and never ending in `0`, so there is
 * always room for a new position between two others. Moving a station changes only its own
 * position. Equal positions are ordered by station ID.
 */
object Positions {
    private const val DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private const val MAX_LENGTH = 100
    private val pattern = Regex("^[0-9A-Za-z]*[1-9A-Za-z]$")

    fun isValid(position: String?): Boolean =
        position != null && position.length <= MAX_LENGTH && pattern.matches(position)

    /** A position after [before] and before [after]; null or blank means that end is open. */
    fun between(before: String?, after: String?): String {
        val low = before?.takeIf { it.isNotEmpty() }
        val high = after?.takeIf { it.isNotEmpty() }
        require(low == null || high == null || low < high) { "'$low' must sort before '$high'" }
        if (high == null && low != null) return after(low)
        return midpoint(low.orEmpty(), high)
    }

    /** [count] short positions in increasing order, spread evenly so that there is room between them. */
    fun spread(count: Int): List<String> {
        if (count <= 0) return emptyList()
        // Strings of one length that do not end in 0, listed in order: the first characters
        // count in base 62, the last one in base 61.
        var length = 1
        var total = 61L
        while (total < count) {
            length++
            total *= 62
        }
        return (0 until count).map { index ->
            val k = ((2L * index + 1) * total) / (2L * count)
            val prefix = StringBuilder()
            var rest = k / 61
            repeat(length - 1) {
                prefix.append(DIGITS[(rest % 62).toInt()])
                rest /= 62
            }
            prefix.reverse().append(DIGITS[1 + (k % 61).toInt()]).toString()
        }
    }

    /**
     * New positions that put the stations in [order], changing as few as possible: the longest
     * run of stations already in order keeps its positions. [current] gives each station's
     * position; a missing or invalid one is replaced. Returns only the stations that change.
     */
    fun reassign(order: List<String>, current: Map<String, String>): Map<String, String> {
        val positions = order.map { current[it]?.takeIf(::isValid) }
        val kept = longestIncreasing(positions)
        val changes = linkedMapOf<String, String>()
        var previous: String? = null
        order.forEachIndexed { index, id ->
            if (index in kept) {
                previous = positions[index]
            } else {
                val next = ((index + 1) until order.size).firstOrNull { it in kept }?.let { positions[it] }
                val position = between(previous, next)
                changes[id] = position
                previous = position
            }
        }
        return changes
    }

    /** Indices of the longest subsequence of non-null, strictly increasing positions. */
    private fun longestIncreasing(positions: List<String?>): Set<Int> {
        val tails = mutableListOf<Int>()
        val parent = IntArray(positions.size) { -1 }
        positions.forEachIndexed { index, position ->
            if (position == null) return@forEachIndexed
            var low = 0
            var high = tails.size
            while (low < high) {
                val mid = (low + high) / 2
                if (positions[tails[mid]]!! < position) low = mid + 1 else high = mid
            }
            if (low > 0) parent[index] = tails[low - 1]
            if (low == tails.size) tails += index else tails[low] = index
        }
        val result = mutableSetOf<Int>()
        var index = tails.lastOrNull() ?: -1
        while (index >= 0) {
            result += index
            index = parent[index]
        }
        return result
    }

    /** The shortest position after [position], so stations added at the end keep short positions. */
    private fun after(position: String): String {
        val index = position.indexOfFirst { it != 'z' }
        if (index < 0) return position + DIGITS[1]
        return position.substring(0, index) + DIGITS[DIGITS.indexOf(position[index]) + 1]
    }

    /** A position strictly between [low] ("" for none) and [high] (null for none). */
    private fun midpoint(low: String, high: String?): String {
        if (high != null) {
            var common = 0
            while (low.getOrElse(common) { '0' } == high[common]) common++
            if (common > 0) return high.substring(0, common) + midpoint(low.drop(common), high.substring(common))
        }
        val lowDigit = if (low.isNotEmpty()) DIGITS.indexOf(low[0]) else 0
        val highDigit = if (high != null) DIGITS.indexOf(high[0]) else DIGITS.length
        return when {
            highDigit - lowDigit > 1 -> DIGITS[(lowDigit + highDigit + 1) / 2].toString()
            high != null && high.length > 1 -> high.substring(0, 1)
            else -> DIGITS[lowDigit] + midpoint(low.drop(1), null)
        }
    }
}
