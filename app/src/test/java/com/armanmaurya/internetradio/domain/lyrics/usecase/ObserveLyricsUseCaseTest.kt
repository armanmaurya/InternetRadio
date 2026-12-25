package com.armanmaurya.internetradio.domain.lyrics.usecase

import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsSearchResult
import com.armanmaurya.internetradio.domain.lyrics.repository.LyricsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ObserveLyricsUseCaseTest {

    private fun lyrics(id: String) = Lyrics(plainLyrics = id, syncedLyrics = null, providerInfo = LyricsProviderInfo(id, id))

    private val a = lyrics("a")
    private val b = lyrics("b")
    private val query = LyricsQuery("Track", "Artist")

    private class FakeRepository(
        private val updates: List<LyricsSearchResult>,
        private val direct: Map<String, Lyrics> = emptyMap()
    ) : LyricsRepository {
        val directCalls = mutableListOf<String>()
        override fun observe(query: LyricsQuery): Flow<LyricsSearchResult> = flowOf(*updates.toTypedArray())
        override suspend fun search(query: LyricsQuery) = updates.last()
        override suspend fun getFromProvider(providerId: String, query: LyricsQuery): Lyrics? {
            directCalls += providerId
            return direct[providerId]
        }
        override suspend fun getByLocator(locator: String): Lyrics? = null
        override fun getProviders(): List<LyricsProviderInfo> = emptyList()
    }

    @Test
    fun `follows the best match as it improves`() = runTest {
        val repo = FakeRepository(
            listOf(LyricsSearchResult.Found(b, listOf(b)), LyricsSearchResult.Found(a, listOf(a, b)))
        )

        val shown = ObserveLyricsUseCase(repo)(query).toList()

        assertEquals(listOf(b, a), shown.map { (it as LyricsSearchResult.Found).selected })
    }

    @Test
    fun `stays on the picked provider and waits for it`() = runTest {
        val repo = FakeRepository(
            listOf(LyricsSearchResult.Found(a, listOf(a)), LyricsSearchResult.Found(a, listOf(a, b)))
        )

        val shown = ObserveLyricsUseCase(repo)(query, selectedProviderId = "b").toList()

        assertEquals(listOf(LyricsSearchResult.Found(b, listOf(a, b))), shown)
        assertEquals(emptyList<String>(), repo.directCalls)
    }

    @Test
    fun `asks the picked provider directly when the search didn't include it`() = runTest {
        val repo = FakeRepository(listOf(LyricsSearchResult.Found(a, listOf(a))), direct = mapOf("b" to b))

        val shown = ObserveLyricsUseCase(repo)(query, selectedProviderId = "b").toList()

        assertEquals(listOf(LyricsSearchResult.Found(b, listOf(a, b))), shown)
    }

    @Test
    fun `picked provider with nothing is not found`() = runTest {
        val repo = FakeRepository(listOf(LyricsSearchResult.NotFound))

        val shown = ObserveLyricsUseCase(repo)(query, selectedProviderId = "b").toList()

        assertEquals(listOf(LyricsSearchResult.NotFound), shown)
    }

    @Test
    fun `passes on not found and unavailable`() = runTest {
        assertEquals(
            listOf(LyricsSearchResult.NotFound),
            ObserveLyricsUseCase(FakeRepository(listOf(LyricsSearchResult.NotFound)))(query).toList()
        )
        assertEquals(
            listOf(LyricsSearchResult.Unavailable),
            ObserveLyricsUseCase(FakeRepository(listOf(LyricsSearchResult.Unavailable)))(query, "b").toList()
        )
    }
}
