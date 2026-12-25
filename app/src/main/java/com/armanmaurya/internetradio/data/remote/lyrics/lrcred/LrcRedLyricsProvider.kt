package com.armanmaurya.internetradio.data.remote.lyrics.lrcred

import android.util.Log
import com.armanmaurya.internetradio.core.utils.TrackSanitizer
import com.armanmaurya.internetradio.data.remote.lyrics.LyricsFetchException
import com.armanmaurya.internetradio.data.remote.lyrics.LyricsProvider
import com.armanmaurya.internetradio.data.remote.lyrics.TtmlParser
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * lrc.red: an archive of Apple-style TTML indexed by ISRC. Search by name, pick the hit that is really
 * the playing song, then download its TTML. No API key.
 */
@Singleton
class LrcRedLyricsProvider @Inject constructor(
    private val lrcRedApi: LrcRedApi
) : LyricsProvider {

    override val info: LyricsProviderInfo = LyricsProviderInfo(
        id = ID,
        displayName = "lrc.red",
        websiteUrl = "https://lrc.red"
    )

    override val priority: Int = 250
    override val supportsSyncedLyrics: Boolean = true

    override suspend fun searchLyrics(query: LyricsQuery): Lyrics? {
        val cleanedTrack = TrackSanitizer.sanitizeTrackInfo(query.trackTitle)
        if (cleanedTrack.isBlank()) return null
        val cleanedArtist = query.artistName?.let { TrackSanitizer.sanitizeTrackInfo(it) }?.takeIf { it.isNotBlank() }

        Log.d("LyricsEngine", "[lrc.red] Searching for track='$cleanedTrack', artist='$cleanedArtist'")

        return try {
            val hits = lrcRedApi.search(track = cleanedTrack, artist = cleanedArtist).results.orEmpty()
            val hit = selectBest(hits, cleanedTrack, cleanedArtist)
            if (hit == null) {
                Log.d("LyricsEngine", "[lrc.red] None of ${hits.size} hits matches '$cleanedTrack'")
                return null
            }
            Log.d("LyricsEngine", "[lrc.red] Matched ${hit.recordingKey} '${hit.trackName}' by '${hit.artistName}' (${hit.timingType})")
            download(hit.recordingKey!!, hit.trackName ?: cleanedTrack, hit.artistName ?: cleanedArtist)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.w("LyricsEngine", "[lrc.red] Network error: ${e.message}")
            throw LyricsFetchException("Network error while fetching lyrics from lrc.red", e)
        } catch (e: HttpException) {
            Log.w("LyricsEngine", "[lrc.red] HTTP error ${e.code()}: ${e.message()}")
            if (e.code() >= 500) throw LyricsFetchException("lrc.red error ${e.code()}", e)
            null
        } catch (e: Exception) {
            Log.w("LyricsEngine", "[lrc.red] Failed: ${e.message}")
            null
        }
    }

    override suspend fun fetchByLocator(token: String): Lyrics? {
        if (token.isBlank()) return null
        return try {
            download(token, trackTitle = null, artistName = null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw LyricsFetchException("Network error while fetching lyrics from lrc.red", e)
        } catch (e: HttpException) {
            if (e.code() >= 500) throw LyricsFetchException("lrc.red error ${e.code()}", e)
            null
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun download(isrc: String, trackTitle: String?, artistName: String?): Lyrics? {
        val ttml = lrcRedApi.getTtml(isrc).use { it.string() }
        val lines = TtmlParser.parse(ttml).takeIf { it.isNotEmpty() } ?: return null
        return Lyrics(
            plainLyrics = lines.joinToString("\n") { it.textWithBackground },
            syncedLyrics = lines,
            providerInfo = info,
            locatorToken = isrc,
            trackTitle = trackTitle,
            artistName = artistName
        )
    }

    companion object {
        const val ID = "lrcred"

        // Words that mark a different recording of the same song.
        private val VERSION_WORDS = setOf(
            "remix", "mix", "live", "acoustic", "instrumental", "karaoke", "cover", "unplugged",
            "reprise", "lofi", "slowed", "sped", "reverb", "nightcore", "demo", "version", "edit"
        )
        private val BRACKETS = Regex("""[(\[][^)\]]*[)\]]""")
        private val FEAT = Regex("""\s+(feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
        private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
        private val ARTIST_SPLIT = Regex("""\s*(,|&|\band\b|\bx\b|\bfeat\.?|\bft\.?|\bfeaturing\b|;|/)\s*""", RegexOption.IGNORE_CASE)

        /**
         * lrc.red answers every search with its closest guesses, even for songs it doesn't have. Accept a
         * hit only when the title matches exactly (ignoring brackets and "feat.") and, when the query has
         * an artist, one of the hit's artists matches too. Prefer word timing, then the search's own order.
         */
        internal fun selectBest(hits: List<LrcRedHit>, track: String, artist: String?): LrcRedHit? {
            val wantedTitle = normalizeTitle(track)
            if (wantedTitle.isEmpty()) return null
            val wantedVersion = versionWords(track)
            val wantedArtists = artist?.let { splitArtists(it) }.orEmpty()

            return hits
                .filter { hit ->
                    val title = hit.trackName ?: return@filter false
                    hit.recordingKey != null &&
                        normalizeTitle(title) == wantedTitle &&
                        versionWords(title) == wantedVersion &&
                        (wantedArtists.isEmpty() || splitArtists(hit.artistName.orEmpty()).any { it in wantedArtists })
                }
                .sortedByDescending { it.timingType.equals("word", ignoreCase = true) }
                .firstOrNull()
        }

        private fun fold(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "").lowercase()

        internal fun normalizeTitle(title: String): String =
            fold(title.replace(BRACKETS, " ").replace(FEAT, "")).replace(NON_WORD, " ").trim()

        private fun versionWords(title: String): Set<String> =
            fold(title).split(NON_WORD).filterTo(mutableSetOf()) { it in VERSION_WORDS }

        internal fun splitArtists(artist: String): Set<String> =
            artist.split(ARTIST_SPLIT)
                .map { fold(it).replace(NON_WORD, " ").trim() }
                .filterTo(mutableSetOf()) { it.isNotEmpty() }
    }
}
