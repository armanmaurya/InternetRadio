package com.armanmaurya.internetradio.domain.model

/** Layout names are unique within one player, ignoring case, and never those of a built-in. */
object PlayerLayoutNames {
    const val CUSTOM = "Custom"

    private val reserved = listOf("Default", "Minimal")
    private val trailingNumber = Regex("""\s+\d+$""")

    fun isTaken(name: String, existing: Collection<String>): Boolean {
        val clean = name.trim()
        return (reserved + existing).any { it.trim().equals(clean, ignoreCase = true) }
    }

    /** [wanted] if it is free, otherwise the first free "Name 2", "Name 3" and so on. */
    fun unique(wanted: String, existing: Collection<String>): String {
        val clean = wanted.trim().ifBlank { CUSTOM }
        if (!isTaken(clean, existing)) return clean
        val base = clean.replace(trailingNumber, "")
        return generateSequence(2) { it + 1 }
            .map { "$base $it" }
            .first { !isTaken(it, existing) }
    }
}
