package com.armanmaurya.internetradio.domain.lyrics.usecase

import com.armanmaurya.internetradio.domain.lyrics.model.LyricsQuery
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsSearchResult
import com.armanmaurya.internetradio.domain.lyrics.repository.LyricsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

/**
 * The lyrics to show for a track, updated as providers answer. In [LyricsSearchResult.Found],
 * `selected` is what to show: the best match so far, or [selectedProviderId]'s lyrics when the user
 * picked a provider (then nothing is shown until that provider answers). The last emission is final.
 */
class ObserveLyricsUseCase @Inject constructor(
    private val repository: LyricsRepository
) {
    operator fun invoke(query: LyricsQuery, selectedProviderId: String? = null): Flow<LyricsSearchResult> = flow {
        var last: LyricsSearchResult? = null
        var shown = false
        repository.observe(query).collect { result ->
            last = result
            if (result is LyricsSearchResult.Found) {
                val chosen = if (selectedProviderId == null) {
                    result.selected
                } else {
                    result.candidates.firstOrNull { it.providerInfo.id.equals(selectedProviderId, ignoreCase = true) }
                }
                if (chosen != null) {
                    shown = true
                    emit(LyricsSearchResult.Found(chosen, result.candidates))
                }
            }
        }

        val final = last
        when {
            shown -> Unit
            final is LyricsSearchResult.Unavailable -> emit(final)
            selectedProviderId != null -> {
                // The picked provider wasn't among the search results (it may be disabled): ask it directly.
                val candidates = (final as? LyricsSearchResult.Found)?.candidates.orEmpty()
                val picked = repository.getFromProvider(selectedProviderId, query)
                emit(if (picked != null) LyricsSearchResult.Found(picked, candidates + picked) else LyricsSearchResult.NotFound)
            }
            else -> emit(LyricsSearchResult.NotFound)
        }
    }
}
