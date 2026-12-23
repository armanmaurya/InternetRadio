package com.armanmaurya.internetradio.core.media.recorder

import com.armanmaurya.internetradio.core.media.STREAM_USER_AGENT

data class RecordingConfig(
    val url: String,
    val title: String,
    val fileNamePrefix: String = "",
    val bitrateKbps: Int? = null,
    val bufferSizeBytes: Int = 8192,
    val connectionTimeoutMs: Long = 15_000L,
    val userAgent: String? = STREAM_USER_AGENT,
    val maxRetryDurationMs: Long = 300_000L,
    val minRetryDelayMs: Long = 1000L,
    val maxRetryDelayMs: Long = 15_000L,
    val maxRetryDurationProvider: (() -> Long)? = null
) {
    fun getMaxRetryDuration(): Long = maxRetryDurationProvider?.invoke() ?: maxRetryDurationMs
}
