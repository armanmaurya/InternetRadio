package com.armanmaurya.internetradio.ui.shared.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel.LyricsUiState

/** What the lyrics area shows, on mobile and TV. */
sealed interface LyricsDisplayState {
    data object Loading : LyricsDisplayState
    data object Error : LyricsDisplayState
    data object NotAvailable : LyricsDisplayState
    data class Synced(val lines: List<Lyrics.Line>, val lyrics: Lyrics?) : LyricsDisplayState
    data class Plain(val plain: String, val lyrics: Lyrics?) : LyricsDisplayState
}

/** Synced lyrics can only follow the song when it's known when the song started. */
fun LyricsUiState.canSync(trackStartTime: Long?): Boolean =
    this is LyricsUiState.Success && !syncedLyrics.isNullOrEmpty() && trackStartTime != null

val LyricsUiState.isWordSynced: Boolean
    get() = this is LyricsUiState.Success &&
        (lyrics?.hasWordSync == true || syncedLyrics?.any { !it.words.isNullOrEmpty() } == true)

/** The lyrics as plain text, taken from the synced lines when there is no plain version. */
val LyricsUiState.plainText: String?
    get() = (this as? LyricsUiState.Success)?.let { state ->
        state.plainLyrics?.takeIf { it.isNotBlank() }
            ?: state.syncedLyrics?.joinToString("\n") { it.text }?.takeIf { it.isNotBlank() }
    }

fun resolveLyricsDisplayState(
    uiState: LyricsUiState,
    trackStartTime: Long?,
    isSyncEnabled: Boolean
): LyricsDisplayState = when (uiState) {
    is LyricsUiState.Loading -> LyricsDisplayState.Loading
    is LyricsUiState.Error -> LyricsDisplayState.Error
    is LyricsUiState.NotAvailable -> LyricsDisplayState.NotAvailable
    is LyricsUiState.Success -> {
        val synced = uiState.syncedLyrics
        val plain = uiState.plainText
        when {
            isSyncEnabled && synced != null && uiState.canSync(trackStartTime) ->
                LyricsDisplayState.Synced(synced, uiState.lyrics)
            plain != null -> LyricsDisplayState.Plain(plain, uiState.lyrics)
            else -> LyricsDisplayState.NotAvailable
        }
    }
}

/** Text of the button that switches between synced and plain lyrics. */
@Composable
fun lyricsSyncLabel(isSynced: Boolean, isWordSynced: Boolean, syncOffsetMs: Long): String = when {
    !isSynced -> stringResource(R.string.lyrics_plain)
    syncOffsetMs != 0L -> "${if (syncOffsetMs > 0) "+" else ""}${syncOffsetMs / 1000f}s"
    isWordSynced -> stringResource(R.string.lyrics_word_synced)
    else -> stringResource(R.string.lyrics_line_synced)
}
