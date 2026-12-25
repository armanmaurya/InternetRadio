package com.armanmaurya.internetradio.data.remote.lyrics.lyricsplus

import android.util.Log
import com.armanmaurya.internetradio.core.utils.TrackSanitizer
import com.armanmaurya.internetradio.data.remote.lyrics.LyricsProvider
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.data.remote.lyrics.LyricsFetchException
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LyricsPlusProvider @Inject constructor(
    private val lyricsPlusApi: LyricsPlusApi
) : LyricsProvider {

    override val info: LyricsProviderInfo = LyricsProviderInfo(
        id = ID,
        displayName = "LyricsPlus",
        websiteUrl = "https://github.com/ibratabian17/LyricsPlus"
    )

    override val priority: Int = 300
    override val supportsSyncedLyrics: Boolean = true

    override suspend fun searchLyrics(query: LyricsQuery): Lyrics? {
        val cleanedTrack = TrackSanitizer.sanitizeTrackInfo(query.trackTitle)
        if (cleanedTrack.isBlank()) return null
        val cleanedArtist = query.artistName?.let { TrackSanitizer.sanitizeTrackInfo(it) }

        Log.d("LyricsEngine", "[LyricsPlus] Searching for title='$cleanedTrack', artist='$cleanedArtist'")

        return try {
            val response = fetchFromMirrors(title = cleanedTrack, artist = cleanedArtist)
            val result = response?.toLyrics(cleanedTrack, cleanedArtist)
            if (result != null) {
                Log.i("LyricsEngine", "[LyricsPlus] Found lyrics (syncedLines=${result.syncedLyrics?.size ?: 0})")
            } else {
                Log.d("LyricsEngine", "[LyricsPlus] No lyrics: ${response?.error ?: "not found"}")
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.w("LyricsEngine", "[LyricsPlus] Network error: ${e.message}")
            throw LyricsFetchException("Network error while fetching lyrics from LyricsPlus", e)
        } catch (e: HttpException) {
            Log.w("LyricsEngine", "[LyricsPlus] HTTP error ${e.code()}: ${e.message()}")
            if (e.code() >= 500) throw LyricsFetchException("LyricsPlus error ${e.code()}", e)
            null
        } catch (e: Exception) {
            Log.w("LyricsEngine", "[LyricsPlus] Failed: ${e.message}")
            null
        }
    }

    override suspend fun fetchByLocator(token: String): Lyrics? {
        val parts = token.split("|", limit = 2)
        val track = parts.getOrNull(0) ?: return null
        val artist = parts.getOrNull(1)?.takeIf { it.isNotBlank() }

        return try {
            fetchFromMirrors(title = track, artist = artist)?.toLyrics(track, artist)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw LyricsFetchException("Network error while fetching lyrics from LyricsPlus", e)
        } catch (e: HttpException) {
            if (e.code() >= 500) throw LyricsFetchException("LyricsPlus error ${e.code()}", e)
            null
        } catch (_: Exception) {
            null
        }
    }

    // The mirror that last answered goes first, so a dead mirror costs one failed call, not one per song.
    @Volatile
    private var preferredMirror: String = MIRRORS.first()

    /**
     * Asks each mirror in turn until one answers. A 404 is a real "not found" from a live mirror, so it
     * ends the search; network errors, 5xx and unreadable replies move on to the next mirror. Returns
     * null for not found; throws the last error when every mirror failed.
     */
    private suspend fun fetchFromMirrors(title: String, artist: String?): LyricsPlusResponse? {
        val preferred = preferredMirror
        var lastError: Exception? = null
        for (mirror in listOf(preferred) + MIRRORS.filter { it != preferred }) {
            try {
                val response = lyricsPlusApi.getLyrics(url = "$mirror/v2/lyrics/get", title = title, artist = artist)
                preferredMirror = mirror
                return response
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                if (e.code() == 404) {
                    preferredMirror = mirror
                    return null
                }
                Log.w("LyricsEngine", "[LyricsPlus] Mirror $mirror answered HTTP ${e.code()}, trying next")
                lastError = e
            } catch (e: Exception) {
                Log.w("LyricsEngine", "[LyricsPlus] Mirror $mirror failed: ${e.message}, trying next")
                lastError = e
            }
        }
        throw lastError ?: IOException("No LyricsPlus mirror answered")
    }

    private fun LyricsPlusResponse.toLyrics(queryTrack: String, queryArtist: String?): Lyrics? {
        val rawLines = lyrics ?: return null
        if (rawLines.isEmpty()) return null

        val parsedLines = rawLines.mapNotNull { line ->
            val time = line.time ?: return@mapNotNull null
            val text = line.text?.trim() ?: ""
            val words = line.syllabus?.mapNotNull { syl ->
                val sTime = syl.time ?: return@mapNotNull null
                val sText = syl.text ?: ""
                val sDuration = syl.duration ?: 0L
                Lyrics.Word(
                    startMs = sTime,
                    endMs = if (sDuration > 0) sTime + sDuration else null,
                    text = sText
                )
            }?.takeIf { it.isNotEmpty() }

            Lyrics.Line(
                timestampMs = time,
                text = text,
                endMs = line.duration?.let { if (it > 0) time + it else null },
                words = words
            )
        }.sortedBy { it.timestampMs }

        if (parsedLines.isEmpty()) return null

        val token = "$queryTrack|${queryArtist.orEmpty()}"

        return Lyrics(
            plainLyrics = parsedLines.joinToString("\n") { it.text },
            syncedLyrics = parsedLines,
            rawLrc = null,
            providerInfo = info,
            locatorToken = token,
            trackTitle = queryTrack,
            artistName = queryArtist
        )
    }

    companion object {
        const val ID = "lyricsplus"

        /** Working mirrors as of 2026-12; others (atomix.one, the vercel.app and workers.dev ones) are gone. */
        val MIRRORS = listOf(
            "https://lyricsplus.binimum.org",
            "https://lyricsplus.prjktla.my.id"
        )
    }
}
