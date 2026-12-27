package com.armanmaurya.internetradio.core.media.recorder.upstream

import androidx.media3.common.ParserException
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource.InvalidResponseCodeException
import com.armanmaurya.internetradio.core.media.recorder.upstream.LoadErrorHandlingPolicy.LoadErrorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class DefaultLoadErrorHandlingPolicyTest {

    private fun delay(
        exception: IOException = SocketTimeoutException(),
        errorCount: Int = 1,
        durationMs: Long = 0,
        maxRetryMs: Long = 300_000
    ) = DefaultLoadErrorHandlingPolicy { maxRetryMs }.getRetryDelayMsFor(LoadErrorInfo(exception, errorCount, durationMs))

    @Test
    fun `it tries again at once, then less and less often`() {
        assertEquals(listOf(0L, 1_000L, 2_000L, 3_000L), (1..4).map { delay(errorCount = it) })
        assertEquals(15_000L, delay(errorCount = 100))
    }

    @Test
    fun `it gives up after the time the user chose`() {
        assertNotNull(delay(durationMs = 299_999))
        assertNull(delay(durationMs = 300_000))
        assertNotNull("Forever", delay(durationMs = Long.MAX_VALUE, maxRetryMs = -1))
    }

    @Test
    fun `a station that is only gone for a while isn't given up`() {
        val errorPage = ParserException.createForMalformedContainer("A web page", null)
        for (error in listOf(UnknownHostException(), InvalidResponseCodeException(503), InvalidResponseCodeException(404), errorPage)) {
            assertNotNull("$error", delay(error, errorCount = 50, durationMs = 299_999))
            assertNull("$error", delay(error, errorCount = 50, durationMs = 300_000))
        }
    }

    @Test
    fun `it doesn't try again what can never work`() {
        assertNull(delay(ParserException.createForUnsupportedContainerFeature("DASH")))
        assertNull(delay(MalformedURLException()))
    }
}
