package com.armanmaurya.internetradio.data.repository

import com.armanmaurya.internetradio.data.remote.lyrics.LyricsProvider
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsSearchResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsRepositoryStreamingTest {

    private class SlowProvider(
        id: String,
        override val priority: Int,
        private val delayMs: Long,
        private val lyrics: ((LyricsProviderInfo) -> Lyrics)?
    ) : LyricsProvider {
        override val info = LyricsProviderInfo(id, id)
        override val supportsSyncedLyrics = true
        override suspend fun searchLyrics(query: LyricsQuery): Lyrics? {
            delay(delayMs)
            return lyrics?.invoke(info)
        }
        override suspend fun fetchByLocator(token: String): Lyrics? = null
    }

    private fun plain(info: LyricsProviderInfo) = Lyrics(plainLyrics = "words", syncedLyrics = null, providerInfo = info)
    private fun lineSynced(info: LyricsProviderInfo) =
        Lyrics(plainLyrics = null, syncedLyrics = listOf(Lyrics.Line(1000L, "line")), providerInfo = info)
    private fun wordSynced(info: LyricsProviderInfo) = Lyrics(
        plainLyrics = null,
        syncedLyrics = listOf(Lyrics.Line(1000L, "word", words = listOf(Lyrics.Word(1000L, 1500L, "word")))),
        providerInfo = info
    )

    private val query = LyricsQuery("Track", "Artist")

    private fun List<LyricsSearchResult>.selectedIds() =
        map { (it as LyricsSearchResult.Found).selected.providerInfo.id }

    @Test
    fun `shows the first answer at once and switches when better lyrics arrive`() = runTest {
        val repository = LyricsRepositoryImpl(
            setOf(
                SlowProvider("word", priority = 100, delayMs = 3_000, lyrics = ::wordSynced),
                SlowProvider("line", priority = 200, delayMs = 500, lyrics = ::lineSynced),
                SlowProvider("plain", priority = 300, delayMs = 1_000, lyrics = ::plain)
            )
        )

        val results = repository.observe(query).toList()

        // The plain answer arrives second but doesn't replace the line-synced one.
        assertEquals(listOf("line", "line", "word"), results.selectedIds())
        assertEquals(listOf(1, 2, 3), results.map { (it as LyricsSearchResult.Found).candidates.size })
        assertEquals(3_000L, currentTime)
    }

    @Test
    fun `a higher-ranked provider of the same kind takes over when it answers`() = runTest {
        val repository = LyricsRepositoryImpl(
            setOf(
                SlowProvider("first", priority = 100, delayMs = 2_000, lyrics = ::lineSynced),
                SlowProvider("second", priority = 200, delayMs = 100, lyrics = ::lineSynced)
            )
        )

        assertEquals(listOf("second", "first"), repository.observe(query).toList().selectedIds())
    }

    @Test
    fun `reports not found once every provider came back empty`() = runTest {
        val repository = LyricsRepositoryImpl(
            setOf(
                SlowProvider("a", priority = 100, delayMs = 100, lyrics = null),
                SlowProvider("b", priority = 200, delayMs = 200, lyrics = null)
            )
        )

        assertEquals(listOf(LyricsSearchResult.NotFound), repository.observe(query).toList())
    }

    @Test
    fun `a repeated song is answered from memory in one step`() = runTest {
        val repository = LyricsRepositoryImpl(
            setOf(
                SlowProvider("word", priority = 100, delayMs = 3_000, lyrics = ::wordSynced),
                SlowProvider("line", priority = 200, delayMs = 500, lyrics = ::lineSynced)
            )
        )
        repository.observe(query).toList()
        val before = currentTime

        val again = repository.observe(query).toList()

        assertEquals(listOf("word"), again.selectedIds())
        assertEquals(before, currentTime)
    }

    @Test
    fun `search returns the final best answer`() = runTest {
        val repository = LyricsRepositoryImpl(
            setOf(
                SlowProvider("word", priority = 100, delayMs = 3_000, lyrics = ::wordSynced),
                SlowProvider("line", priority = 200, delayMs = 500, lyrics = ::lineSynced)
            )
        )

        val result = repository.search(query) as LyricsSearchResult.Found

        assertEquals("word", result.selected.providerInfo.id)
    }
}
