package com.armanmaurya.internetradio.core.media.recorder.upstream

import androidx.annotation.OptIn
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import com.armanmaurya.internetradio.core.media.recorder.upstream.LoadErrorHandlingPolicy.LoadErrorInfo
import java.io.IOException
import java.net.MalformedURLException

/**
 * Tries for as long as the user chose, from the first connection on. Whatever a station answers instead of audio,
 * such as an error or a web page, may only be there while it restarts.
 */
@OptIn(UnstableApi::class)
internal class DefaultLoadErrorHandlingPolicy(
    /** Negative for no limit. It's asked for each time, as the user can change it while recording. */
    private val maxRetryDurationMs: () -> Long
) : LoadErrorHandlingPolicy {

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorInfo): Long? {
        val maxDurationMs = maxRetryDurationMs()
        return when {
            isUnsupported(loadErrorInfo.exception) -> null
            maxDurationMs >= 0 && loadErrorInfo.durationMs >= maxDurationMs -> null
            else -> ((loadErrorInfo.errorCount - 1) * 1_000L).coerceAtMost(MAX_DELAY_MS)
        }
    }

    private fun isUnsupported(exception: IOException) =
        exception is MalformedURLException || (exception is ParserException && !exception.contentIsMalformed)

    private companion object {
        const val MAX_DELAY_MS = 15_000L
    }
}
