package com.armanmaurya.internetradio.core.media.recorder.upstream

import java.io.IOException

/** Decides whether to go on trying when a station can't be reached. */
internal interface LoadErrorHandlingPolicy {

    class LoadErrorInfo(
        val exception: IOException,
        /** How often it failed in a row, including this time. */
        val errorCount: Int,
        /** How long there has been no audio. */
        val durationMs: Long
    )

    /** How long to wait before the next try, or null to give up. */
    fun getRetryDelayMsFor(loadErrorInfo: LoadErrorInfo): Long?
}
