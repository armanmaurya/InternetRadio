package com.armanmaurya.internetradio.data.remote

/**
 * How long OkHttp may keep a response, for servers that don't say so themselves. Returns the
 * Cache-Control value to put on the response, or null to leave the response as the server sent it.
 */
object HttpCachePolicy {

    private const val DAY_SECONDS = 24 * 60 * 60

    /** Lyrics servers: a song's lyrics rarely change, so keep them a month. */
    val LYRICS_HOSTS = setOf(
        "lrclib.net",
        "lrc.red",
        "api.betterlyrics.org",
        "unison.betterlyrics.org",
        "lyricsplus.binimum.org",
        "lyricsplus.prjktla.my.id",
        "krcs.kugou.com"
    )

    fun cacheControlFor(host: String, path: String, responseCode: Int): String? = when {
        // Only answers with lyrics: "not found" (404) and "not cached upstream" (401) are asked again.
        host in LYRICS_HOSTS ->
            if (responseCode == 200) "public, max-age=${30 * DAY_SECONDS}" else null
        // Radio Browser
        path.contains("stations/search") ->
            "public, max-age=$DAY_SECONDS, stale-if-error=${7 * DAY_SECONDS}"
        path.contains("countries") || path.contains("languages") || path.contains("tags") ->
            "public, max-age=${7 * DAY_SECONDS}, stale-if-error=${30 * DAY_SECONDS}"
        else -> null
    }
}
