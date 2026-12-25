package com.armanmaurya.internetradio.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HttpCachePolicyTest {

    @Test
    fun `keeps lyrics answers for a month`() {
        HttpCachePolicy.LYRICS_HOSTS.forEach { host ->
            assertEquals(host, "public, max-age=2592000", HttpCachePolicy.cacheControlFor(host, "/anything", 200))
        }
    }

    @Test
    fun `asks lyrics servers again after not found or errors`() {
        assertNull(HttpCachePolicy.cacheControlFor("lrclib.net", "/api/search", 404))
        assertNull(HttpCachePolicy.cacheControlFor("api.betterlyrics.org", "/getLyrics", 401))
        assertNull(HttpCachePolicy.cacheControlFor("lrc.red", "/api/v1", 503))
    }

    @Test
    fun `keeps the radio browser rules`() {
        assertEquals(
            "public, max-age=86400, stale-if-error=604800",
            HttpCachePolicy.cacheControlFor("de1.api.radio-browser.info", "/json/stations/search", 200)
        )
        assertEquals(
            "public, max-age=604800, stale-if-error=2592000",
            HttpCachePolicy.cacheControlFor("de1.api.radio-browser.info", "/json/tags", 200)
        )
        assertNull(HttpCachePolicy.cacheControlFor("de1.api.radio-browser.info", "/json/stations/byuuid", 200))
    }

    @Test
    fun `leaves other servers alone`() {
        assertNull(HttpCachePolicy.cacheControlFor("itunes.apple.com", "/search", 200))
    }
}
