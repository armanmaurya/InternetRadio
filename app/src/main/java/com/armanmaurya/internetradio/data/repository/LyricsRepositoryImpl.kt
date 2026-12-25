package com.armanmaurya.internetradio.data.repository

import android.util.Log
import com.armanmaurya.internetradio.core.utils.TrackSanitizer
import com.armanmaurya.internetradio.data.remote.lyrics.LyricsFetchException
import com.armanmaurya.internetradio.data.remote.lyrics.LyricsProvider
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsSearchResult
import com.armanmaurya.internetradio.domain.lyrics.repository.LyricsRepository
import com.armanmaurya.internetradio.domain.repository.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LyricsRepositoryImpl @Inject constructor(
    private val providers: Set<@JvmSuppressWildcards LyricsProvider>,
    private val settingsRepository: SettingsRepository? = null
) : LyricsRepository {

    private sealed interface CacheEntry {
        data class Found(val lyrics: Lyrics, val allCandidates: List<Lyrics> = emptyList()) : CacheEntry
        data class NotFound(val atMs: Long) : CacheEntry
    }

    private data class CandidateResult(
        val index: Int,
        val provider: LyricsProvider,
        val lyrics: Lyrics
    )

    // Songs repeat on radio stations; remember recent answers so they aren't fetched again.
    private val cache = object : LinkedHashMap<String, CacheEntry>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?) = size > CACHE_SIZE
    }

    override suspend fun search(query: LyricsQuery): LyricsSearchResult = observe(query).last()

    override fun observe(query: LyricsQuery): Flow<LyricsSearchResult> = channelFlow {
        try {
            searchAllProviders(query) { send(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Lyrics search failed for '${query.trackTitle}': ${e.message}")
            send(LyricsSearchResult.Unavailable)
        }
    }

    private suspend fun searchAllProviders(
        rawQuery: LyricsQuery,
        report: suspend (LyricsSearchResult) -> Unit
    ) {
        val cleanedTrack = TrackSanitizer.sanitizeTrackInfo(rawQuery.trackTitle)
        if (cleanedTrack.isBlank()) {
            report(LyricsSearchResult.NotFound)
            return
        }
        val cleanedArtist = rawQuery.artistName?.let { TrackSanitizer.sanitizeTrackInfo(it) }
        val key = "${cleanedTrack.lowercase()}|${cleanedArtist?.lowercase().orEmpty()}"

        when (val entry = cachedLookup(key)) {
            is CacheEntry.Found -> {
                Log.d(TAG, "Cache HIT for '$key' -> [${entry.lyrics.providerInfo.displayName}] (${entry.allCandidates.size} candidates)")
                report(LyricsSearchResult.Found(entry.lyrics, entry.allCandidates))
                return
            }
            is CacheEntry.NotFound -> {
                Log.d(TAG, "Cache HIT (not found) for '$key'")
                report(LyricsSearchResult.NotFound)
                return
            }
            null -> Unit
        }

        Log.d(TAG, "Searching lyrics for '$cleanedTrack' (artist='${cleanedArtist.orEmpty()}')")

        val query = LyricsQuery(trackTitle = cleanedTrack, artistName = cleanedArtist)

        val appPrefs = settingsRepository?.appPreferencesFlow?.firstOrNull()
        val enabledSet = appPrefs?.enabledLyricsProviders
        val customOrder = appPrefs?.lyricsProviderOrder

        val sortedProviders = providers
            .filter { provider -> enabledSet == null || provider.info.id in enabledSet }
            .sortedWith(compareBy(
                { provider ->
                    val idx = customOrder?.indexOf(provider.info.id) ?: -1
                    if (idx >= 0) idx else Int.MAX_VALUE
                },
                { it.priority }
            ))

        Log.d(TAG, "Active providers (parallel query): ${sortedProviders.map { it.info.displayName }}")

        // Answers arrive in any order; each usable one is reported with the best match so far, so the
        // UI can show lyrics right away and switch when a better kind (word > line > plain) or a
        // higher-ranked provider of the same kind answers.
        val candidates = mutableListOf<CandidateResult>()
        val lock = Mutex()
        coroutineScope {
            sortedProviders.forEachIndexed { index, provider ->
                launch {
                    val lyrics = queryProvider(provider, query) ?: return@launch
                    lock.withLock {
                        candidates += CandidateResult(index, provider, lyrics)
                        candidates.sortBy { it.index }
                        report(LyricsSearchResult.Found(bestOf(candidates), candidates.map { it.lyrics }))
                    }
                }
            }
        }

        val finalLyrics = candidates.takeIf { it.isNotEmpty() }?.let { bestOf(it) }
        if (finalLyrics != null) {
            Log.i(TAG, "SUCCESS: Selected best ${finalLyrics.syncKind()} lyrics from [${finalLyrics.providerInfo.displayName}]. Locator: ${finalLyrics.locator}")
        } else {
            Log.w(TAG, "No lyrics found from any provider for '$cleanedTrack'")
        }

        synchronized(cache) {
            cache[key] = if (finalLyrics != null) {
                CacheEntry.Found(finalLyrics, candidates.map { it.lyrics })
            } else {
                CacheEntry.NotFound(System.currentTimeMillis())
            }
        }
        if (finalLyrics == null) report(LyricsSearchResult.NotFound)
    }

    /** One provider's usable answer, or null when it has none, fails or times out. */
    private suspend fun queryProvider(provider: LyricsProvider, query: LyricsQuery): Lyrics? =
        try {
            Log.d(TAG, "Querying provider [${provider.info.displayName}]...")
            val result = withTimeoutOrNull(SEARCH_TIMEOUT_MS) { provider.searchLyrics(query) }
            if (result != null) {
                Log.d(TAG, "Provider [${provider.info.displayName}] returned (hasWordSync=${result.hasWordSync}, syncedLines=${result.syncedLyrics?.size ?: 0}, isPlain=${!result.plainLyrics.isNullOrBlank()})")
            } else {
                Log.d(TAG, "Provider [${provider.info.displayName}] had no lyrics or timed out.")
            }
            result?.takeIf { it.isUsable() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: LyricsFetchException) {
            Log.w(TAG, "Provider [${provider.info.displayName}] failed: ${e.message}")
            null
        } catch (e: Exception) {
            Log.w(TAG, "Provider [${provider.info.displayName}] error: ${e.message}")
            null
        }

    /** Word-synced beats line-synced beats plain; within a kind, the user's provider order decides. */
    private fun bestOf(candidates: List<CandidateResult>): Lyrics =
        candidates.minWith(compareBy({ it.lyrics.syncTier() }, { it.index })).lyrics

    private fun Lyrics.isUsable(): Boolean =
        hasWordSync || !syncedLyrics.isNullOrEmpty() || !plainLyrics.isNullOrBlank()

    private fun Lyrics.syncTier(): Int = when {
        hasWordSync -> 0
        !syncedLyrics.isNullOrEmpty() -> 1
        else -> 2
    }

    private fun Lyrics.syncKind(): String = when (syncTier()) {
        0 -> "word-synced"
        1 -> "line-synced"
        else -> "plain"
    }

    override suspend fun getFromProvider(providerId: String, query: LyricsQuery): Lyrics? {
        val cleanedTrack = TrackSanitizer.sanitizeTrackInfo(query.trackTitle)
        if (cleanedTrack.isBlank()) return null
        val cleanedArtist = query.artistName?.let { TrackSanitizer.sanitizeTrackInfo(it) }
        val provider = providers.firstOrNull { it.info.id.equals(providerId, ignoreCase = true) } ?: return null

        val cleanedQuery = LyricsQuery(
            trackTitle = cleanedTrack,
            artistName = cleanedArtist?.takeIf { it.isNotBlank() }
        )
        return try {
            withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                provider.searchLyrics(cleanedQuery)
            }
        } catch (e: Exception) {
            Log.w(TAG, "getFromProvider error for '$providerId': ${e.message}")
            null
        }
    }

    override fun getProviders(): List<LyricsProviderInfo> {
        return providers.map { it.info }
    }

    override suspend fun getByLocator(locator: String): Lyrics? {
        Log.d(TAG, "Fetching lyrics by locator: '$locator'")
        val colonIndex = locator.indexOf(':')
        if (colonIndex <= 0) {
            Log.w(TAG, "Invalid locator format: '$locator'")
            return null
        }
        val providerId = locator.substring(0, colonIndex)
        val token = locator.substring(colonIndex + 1)

        val provider = providers.firstOrNull { it.info.id.equals(providerId, ignoreCase = true) }
        if (provider == null) {
            Log.w(TAG, "Provider '$providerId' not found for locator '$locator'")
            return null
        }

        return try {
            val result = provider.fetchByLocator(token)
            if (result != null) {
                Log.i(TAG, "Successfully resolved locator '$locator' via [${provider.info.displayName}]")
            } else {
                Log.w(TAG, "Provider [${provider.info.displayName}] could not resolve token '$token'")
            }
            result
        } catch (e: Exception) {
            Log.e(TAG, "Error resolving locator '$locator': ${e.message}", e)
            null
        }
    }

    private fun cachedLookup(key: String): CacheEntry? = synchronized(cache) {
        when (val entry = cache[key]) {
            is CacheEntry.NotFound ->
                if (System.currentTimeMillis() - entry.atMs > NOT_FOUND_TTL_MS) {
                    cache.remove(key)
                    null
                } else {
                    entry
                }
            else -> entry
        }
    }

    companion object {
        private const val TAG = "LyricsEngine"
        private const val CACHE_SIZE = 100
        private const val NOT_FOUND_TTL_MS = 30 * 60 * 1000L
        private const val SEARCH_TIMEOUT_MS = 10_000L
    }
}
