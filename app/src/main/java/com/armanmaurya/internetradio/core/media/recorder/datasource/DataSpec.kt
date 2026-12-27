package com.armanmaurya.internetradio.core.media.recorder.datasource

/** What to read from where. */
internal class DataSpec(
    val url: String,
    val position: Long = 0L,
    /** How many bytes from [position] on, or null for all there are. */
    val length: Long? = null,
    /** What to add to the request. */
    val headers: Map<String, String> = emptyMap()
)
