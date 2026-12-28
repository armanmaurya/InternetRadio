@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.armanmaurya.internetradio.ui.mobile.screens.player.tabs.lyrics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import com.armanmaurya.internetradio.R
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import com.armanmaurya.internetradio.domain.lyrics.model.sungFraction
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.drawscope.clipPath
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.ui.mobile.screens.player.LocalPlayerAwake
import com.armanmaurya.internetradio.ui.mobile.screens.player.awaitAwake
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel.LyricsUiState
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Shape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.ui.platform.LocalContext
import com.armanmaurya.internetradio.core.utils.LyricsExporter
import com.armanmaurya.internetradio.domain.lyrics.model.LyricsProviderInfo
import kotlin.math.abs
import kotlinx.coroutines.launch

private sealed interface LyricsDisplayState {
    data object Loading : LyricsDisplayState
    data object Error : LyricsDisplayState
    data object NotAvailable : LyricsDisplayState
    data class Synced(val lines: List<Lyrics.Line>, val lyrics: Lyrics?, val isWordSynced: Boolean) : LyricsDisplayState
    data class Plain(val plain: String, val lyrics: Lyrics?) : LyricsDisplayState
}

@Composable
fun LyricsTab(
    listState: LazyListState,
    nestedScrollConnection: NestedScrollConnection,
    lyricsUiState: LyricsUiState,
    trackStartTime: Long?,
    syncOffsetMs: Long,
    isPlaying: Boolean,
    getCurrentPosition: () -> Long,
    onSyncOffsetChange: (Long) -> Unit,
    playbackSpeed: Float = 1.0f,
    onDownloadLyrics: ((Lyrics) -> Unit)? = null,
    currentTrack: String? = null,
    currentArtist: String? = null,
    customQueryTitle: String? = null,
    customQueryArtist: String? = null,
    selectedProviderId: String? = null,
    onSearchLyrics: ((String, String?) -> Unit)? = null,
    onSelectProvider: ((String?) -> Unit)? = null,
    onResetQuery: (() -> Unit)? = null,
    lineStyle: TextStyle = MaterialTheme.typography.headlineMedium,
    lineAlign: TextAlign = TextAlign.Start
) {
    var isSyncEnabled by rememberSaveable { mutableStateOf(true) }
    var showLyricsOptionsSheet by rememberSaveable { mutableStateOf(false) }
    var showControls by rememberSaveable { mutableStateOf(true) }
    var controlInteractionTick by remember { mutableIntStateOf(0) }
    var lastKnownCandidates by remember { mutableStateOf<List<Lyrics>>(emptyList()) }
    var lastKnownLyrics by remember { mutableStateOf<Lyrics?>(null) }

    LaunchedEffect(currentTrack) {
        lastKnownCandidates = emptyList()
        lastKnownLyrics = null
    }

    LaunchedEffect(lyricsUiState) {
        if (lyricsUiState is LyricsUiState.Success) {
            lastKnownCandidates = lyricsUiState.allCandidates
            lastKnownLyrics = lyricsUiState.lyrics
        }
    }

    val context = LocalContext.current
    var pendingExportPayload by remember { mutableStateOf<LyricsExporter.ExportPayload?>(null) }
    val downloadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null && pendingExportPayload != null) {
            LyricsExporter.writeToUri(context, uri, pendingExportPayload!!.content)
        }
        pendingExportPayload = null
    }

    val successState = lyricsUiState as? LyricsUiState.Success
    val currentLyrics = successState?.lyrics
    val synced = successState?.syncedLyrics
    val plain = successState?.plainLyrics?.takeIf { it.isNotBlank() }
        ?: synced?.joinToString("\n") { it.text }?.takeIf { it.isNotBlank() }
    val canSync = !synced.isNullOrEmpty() && trackStartTime != null
    val isCurrentlySynced = canSync && isSyncEnabled
    val isWordSynced = currentLyrics?.hasWordSync == true ||
        synced?.any { !it.words.isNullOrEmpty() } == true
    val hasLyrics = successState != null && (!synced.isNullOrEmpty() || !plain.isNullOrEmpty())
    val controlsVisible = showControls || !hasLyrics

    LaunchedEffect(showControls, hasLyrics, showLyricsOptionsSheet, controlInteractionTick) {
        if (showControls && hasLyrics && !showLyricsOptionsSheet) {
            delay(3500L)
            showControls = false
        }
    }

    val bottomFadeStop by animateFloatAsState(
        targetValue = if (controlsVisible && hasLyrics) 0.85f else 0.95f,
        animationSpec = tween(300),
        label = "lyricsBottomFadeStop"
    )
    val contentBottomPadding by animateDpAsState(
        targetValue = if (controlsVisible && hasLyrics) 128.dp else 24.dp,
        animationSpec = tween(300),
        label = "lyricsBottomPadding"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(hasLyrics) {
                if (!hasLyrics) return@pointerInput
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var moved = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            val heldMs = change.uptimeMillis - down.uptimeMillis
                            if (!moved && !change.isConsumed && heldMs < viewConfiguration.longPressTimeoutMillis) {
                                change.consume()
                                showControls = !showControls
                                if (showControls) controlInteractionTick++
                            }
                            break
                        }
                        if (abs(change.position.x - down.position.x) > touchSlop ||
                            abs(change.position.y - down.position.y) > touchSlop
                        ) {
                            moved = true
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Inner box with the gradient blur mask
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(nestedScrollConnection)
                .graphicsLayer { alpha = 0.99f }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.08f to Color.Black,
                            bottomFadeStop to Color.Black,
                            1f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val displayState = remember(lyricsUiState, trackStartTime, isSyncEnabled) {
                when (lyricsUiState) {
                    is LyricsUiState.Loading -> LyricsDisplayState.Loading
                    is LyricsUiState.Error -> LyricsDisplayState.Error
                    is LyricsUiState.NotAvailable -> LyricsDisplayState.NotAvailable
                    is LyricsUiState.Success -> {
                        val synced = lyricsUiState.syncedLyrics
                        val plain = lyricsUiState.plainLyrics?.takeIf { it.isNotBlank() }
                            ?: synced?.joinToString("\n") { it.text }?.takeIf { it.isNotBlank() }
                        val isWordSynced = lyricsUiState.lyrics?.hasWordSync == true ||
                            synced?.any { !it.words.isNullOrEmpty() } == true

                        if (synced != null && trackStartTime != null && isSyncEnabled) {
                            LyricsDisplayState.Synced(synced, lyricsUiState.lyrics, isWordSynced)
                        } else if (!plain.isNullOrEmpty()) {
                            LyricsDisplayState.Plain(plain, lyricsUiState.lyrics)
                        } else {
                            LyricsDisplayState.NotAvailable
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = displayState,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(350)) + slideInVertically(animationSpec = tween(350)) { height -> height / 16 })
                        .togetherWith(fadeOut(animationSpec = tween(200)))
                },
                label = "lyricsDisplayTransition",
                modifier = Modifier.fillMaxSize(),
                // Better lyrics for the same song arrive as a new Synced/Plain state: update the shown
                // view in place (it fades and re-centers itself) instead of rebuilding it.
                contentKey = { state -> state::class }
            ) { state ->
                when (state) {
                    is LyricsDisplayState.Loading -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            item {
                                LoadingIndicator(color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    is LyricsDisplayState.Error -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            item {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.error_something_went_wrong),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FilledTonalButton(
                                        onClick = { showLyricsOptionsSheet = true }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(text = stringResource(R.string.lyrics_search_query_button))
                                    }
                                }
                            }
                        }
                    }
                    is LyricsDisplayState.NotAvailable -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            item {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.player_lyrics_not_available),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FilledTonalButton(
                                        onClick = { showLyricsOptionsSheet = true }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(text = stringResource(R.string.lyrics_search_query_button))
                                    }
                                }
                            }
                        }
                    }
                    is LyricsDisplayState.Synced -> {
                        SyncedLyricsView(
                            lines = state.lines,
                            listState = listState,
                            trackStartTime = trackStartTime ?: 0L,
                            syncOffsetMs = syncOffsetMs,
                            isPlaying = isPlaying,
                            playbackSpeed = playbackSpeed,
                            getCurrentPosition = getCurrentPosition,
                            providerInfo = state.lyrics?.providerInfo,
                            hasWordSync = state.isWordSynced,
                            onOpenOptions = { showLyricsOptionsSheet = true },
                            lineStyle = lineStyle,
                            lineAlign = lineAlign,
                            bottomPadding = contentBottomPadding
                        )
                    }
                    is LyricsDisplayState.Plain -> {
                        PlainLyricsView(
                            lyrics = state.plain,
                            listState = listState,
                            providerInfo = state.lyrics?.providerInfo,
                            onOpenOptions = { showLyricsOptionsSheet = true },
                            lineStyle = lineStyle,
                            lineAlign = lineAlign,
                            bottomPadding = contentBottomPadding
                        )
                    }
                }
            }
        }

        // Overlay Action Bar / Buttons (tap lyrics to show/hide, auto-hides when lyrics are shown)
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(animationSpec = tween(220)) + slideInVertically(animationSpec = tween(220)) { it / 3 },
            exit = fadeOut(animationSpec = tween(220)) + slideOutVertically(animationSpec = tween(220)) { it / 3 },
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
        ) {
            LyricsControlsBar(
                canSync = canSync,
                hasLyrics = hasLyrics,
                isCurrentlySynced = isCurrentlySynced,
                isWordSynced = isWordSynced,
                syncOffsetMs = syncOffsetMs,
                canDownload = hasLyrics && currentLyrics != null,
                onOpenOptions = {
                    controlInteractionTick++
                    showLyricsOptionsSheet = true
                },
                onToggleSync = {
                    controlInteractionTick++
                    if (canSync) isSyncEnabled = !isSyncEnabled
                },
                onDelaySync = {
                    controlInteractionTick++
                    onSyncOffsetChange(syncOffsetMs - 500L)
                },
                onAdvanceSync = {
                    controlInteractionTick++
                    onSyncOffsetChange(syncOffsetMs + 500L)
                },
                onDownload = {
                    controlInteractionTick++
                    if (currentLyrics != null) {
                        if (onDownloadLyrics != null) {
                            onDownloadLyrics(currentLyrics)
                        } else {
                            val payload = LyricsExporter.prepareExport(currentLyrics)
                            pendingExportPayload = payload
                            downloadLauncher.launch(payload.defaultFileName)
                        }
                    }
                }
            )
        }

        if (showLyricsOptionsSheet) {
            val allCandidates = (lyricsUiState as? LyricsUiState.Success)?.allCandidates?.takeIf { it.isNotEmpty() } ?: lastKnownCandidates
            val activeLyrics = (lyricsUiState as? LyricsUiState.Success)?.lyrics ?: lastKnownLyrics
            val initialTitle = customQueryTitle ?: currentTrack ?: activeLyrics?.trackTitle ?: ""
            val initialArtist = customQueryArtist ?: currentArtist ?: activeLyrics?.artistName ?: ""

            LyricsOptionsBottomSheet(
                onDismissRequest = { showLyricsOptionsSheet = false },
                currentTrackTitle = initialTitle,
                currentArtistName = initialArtist,
                streamTrackTitle = currentTrack,
                streamArtistName = currentArtist,
                allCandidates = allCandidates,
                selectedProviderId = selectedProviderId,
                activeLyrics = activeLyrics,
                onSearch = { title, artist ->
                    onSearchLyrics?.invoke(title, artist)
                },
                onSelectProvider = { providerId ->
                    onSelectProvider?.invoke(providerId)
                },
                onResetToTrack = {
                    onResetQuery?.invoke()
                }
            )
        }
    }
}

@Composable
private fun LyricsControlsBar(
    canSync: Boolean,
    hasLyrics: Boolean,
    isCurrentlySynced: Boolean,
    isWordSynced: Boolean,
    syncOffsetMs: Long,
    canDownload: Boolean,
    onOpenOptions: () -> Unit,
    onToggleSync: () -> Unit,
    onDelaySync: () -> Unit,
    onAdvanceSync: () -> Unit,
    onDownload: () -> Unit
) {
    val cornerRadius by animateDpAsState(
        targetValue = if (isCurrentlySynced) 12.dp else 50.dp,
        animationSpec = tween(300),
        label = "lyricsCornerRadius"
    )
    val sideRotation by animateFloatAsState(
        targetValue = if (isCurrentlySynced) 0f else 90f,
        animationSpec = tween(300),
        label = "lyricsSideRotation"
    )
    val buttonText = when {
        !hasLyrics || !isCurrentlySynced -> stringResource(R.string.lyrics_plain)
        syncOffsetMs != 0L -> "${if (syncOffsetMs > 0) "+" else ""}${syncOffsetMs / 1000f}s"
        isWordSynced -> stringResource(R.string.lyrics_word_synced)
        else -> stringResource(R.string.lyrics_line_synced)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isWide = maxWidth >= 340.dp
        val canFitThreeButtonsOnOneRow = maxWidth >= 230.dp
        val iconSize = if (isWide) 48.dp else 40.dp
        val pillHeight = if (isWide) 48.dp else 40.dp
        val pillContentPadding = if (isWide) {
            ButtonDefaults.ContentPadding
        } else {
            PaddingValues(horizontal = 14.dp, vertical = 0.dp)
        }
        val pillTextStyle = if (isWide) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall

        @Composable
        fun OptionsButton() {
            FilledTonalIconButton(
                onClick = onOpenOptions,
                modifier = Modifier.size(iconSize)
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = stringResource(R.string.lyrics_cd_options)
                )
            }
        }

        @Composable
        fun DownloadButton() {
            FilledTonalIconButton(
                onClick = onDownload,
                enabled = canDownload,
                modifier = Modifier.size(iconSize)
            ) {
                Icon(
                    imageVector = Icons.Default.FileDownload,
                    contentDescription = stringResource(R.string.lyrics_download)
                )
            }
        }

        @Composable
        fun SyncGroup(spacing: Dp) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing)
            ) {
                AnimatedVisibility(
                    visible = isCurrentlySynced,
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally()
                ) {
                    FilledTonalIconButton(
                        onClick = onDelaySync,
                        modifier = Modifier.size(iconSize)
                    ) {
                        Icon(
                            Icons.Default.Remove,
                            contentDescription = stringResource(R.string.player_cd_delay_lyrics),
                            modifier = Modifier.graphicsLayer { rotationZ = -sideRotation }
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onToggleSync,
                    enabled = canSync && hasLyrics,
                    shape = RoundedCornerShape(cornerRadius),
                    contentPadding = pillContentPadding,
                    modifier = Modifier
                        .height(pillHeight)
                        .weight(1f, fill = false)
                        .zIndex(1f)
                ) {
                    Text(
                        text = buttonText,
                        style = pillTextStyle,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.animateContentSize()
                    )
                }

                AnimatedVisibility(
                    visible = isCurrentlySynced,
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally()
                ) {
                    FilledTonalIconButton(
                        onClick = onAdvanceSync,
                        modifier = Modifier.size(iconSize)
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = stringResource(R.string.player_cd_fast_forward_lyrics),
                            modifier = Modifier.graphicsLayer { rotationZ = sideRotation }
                        )
                    }
                }
            }
        }

        val useSingleRow = isWide || (!isCurrentlySynced && canFitThreeButtonsOnOneRow)
        if (useSingleRow) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isWide) 20.dp else 12.dp,
                        vertical = if (isWide) 16.dp else 12.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OptionsButton()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    SyncGroup(spacing = if (isWide) 12.dp else 8.dp)
                }
                DownloadButton()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SyncGroup(spacing = 8.dp)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OptionsButton()
                    DownloadButton()
                }
            }
        }
    }
}

@Composable
fun PlainLyricsView(
    lyrics: String,
    listState: LazyListState,
    providerInfo: LyricsProviderInfo? = null,
    onOpenOptions: (() -> Unit)? = null,
    lineStyle: TextStyle = MaterialTheme.typography.headlineMedium,
    lineAlign: TextAlign = TextAlign.Start,
    bottomPadding: Dp = 120.dp
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        contentPadding = PaddingValues(top = 48.dp, bottom = bottomPadding)
    ) {
        item {
            Text(
                text = lyrics,
                style = lineStyle, // match synced lyrics
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = lineAlign,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            LyricsProviderFooter(
                providerInfo = providerInfo,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 32.dp)
            )
        }
    }
}

@Composable
private fun LyricsProviderFooter(
    providerInfo: LyricsProviderInfo?,
    modifier: Modifier = Modifier
) {
    val providerName = providerInfo?.displayName ?: stringResource(R.string.lyrics_provider_lrclib)
    val poweredByPrefix = stringResource(R.string.lyrics_powered_by).trimEnd()
    Text(
        text = "$poweredByPrefix $providerName",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    )
}

internal data class TimedWordRange(
    val startOffset: Int,
    val endOffset: Int,
    val startMs: Long,
    val endMs: Long
)

private const val DEFAULT_FALLBACK_LINE_MS = 5_000L
private const val DEFAULT_FALLBACK_WORD_MS = 500L

/**
 * Maps a line's timed [Lyrics.Word] entries onto character ranges within [Lyrics.Line.text].
 * Returns an empty list if the line has no word timings or cannot be matched to [Lyrics.Line.text].
 */
internal fun resolveWordRanges(
    line: Lyrics.Line,
    nextLineStartMs: Long?
): List<TimedWordRange> {
    val words = line.words
    if (words.isNullOrEmpty() || line.text.isBlank()) return emptyList()

    val lineEndMs = line.endMs ?: nextLineStartMs ?: (line.timestampMs + DEFAULT_FALLBACK_LINE_MS)
    val ranges = ArrayList<TimedWordRange>(words.size)
    var cursor = 0

    for (i in words.indices) {
        val word = words[i]
        val token = word.text.trim()
        if (token.isEmpty()) continue

        val matchIdx = line.text.indexOf(token, startIndex = cursor, ignoreCase = true)
        if (matchIdx < 0) return emptyList()

        val endOffset = matchIdx + token.length
        val rawEndMs = word.endMs
            ?: words.getOrNull(i + 1)?.startMs
            ?: lineEndMs.takeIf { it > word.startMs }
            ?: (word.startMs + DEFAULT_FALLBACK_WORD_MS)
        val endMs = rawEndMs.coerceAtLeast(word.startMs + 1L)

        ranges.add(
            TimedWordRange(
                startOffset = matchIdx,
                endOffset = endOffset,
                startMs = word.startMs,
                endMs = endMs
            )
        )
        cursor = endOffset
    }

    return ranges
}

private data class WipeSplit(
    val lineIndex: Int,
    val splitX: Float,
    val isRtl: Boolean
)

private fun resolveWordWipeSplit(
    ranges: List<TimedWordRange>,
    timeMs: Long,
    layoutResult: TextLayoutResult,
    textLength: Int
): WipeSplit? {
    if (ranges.isEmpty() || textLength <= 0) return null

    val activeIdx = ranges.indexOfLast { timeMs >= it.startMs }.coerceAtLeast(0)
    val active = ranges[activeIdx]
    val duration = (active.endMs - active.startMs).coerceAtLeast(1L)
    val wordProgress = ((timeMs - active.startMs).toFloat() / duration).coerceIn(0f, 1f)

    val startChar = active.startOffset.coerceIn(0, textLength - 1)
    val endChar = (active.endOffset - 1).coerceIn(startChar, textLength - 1)
    val startLine = layoutResult.getLineForOffset(startChar)
    val endLine = layoutResult.getLineForOffset(endChar)
    val isRtl = layoutResult.getParagraphDirection(startLine) == ResolvedTextDirection.Rtl

    if (startLine == endLine) {
        val startBox = layoutResult.getBoundingBox(startChar)
        val endBox = layoutResult.getBoundingBox(endChar)
        val splitX = if (isRtl) {
            startBox.right - (startBox.right - endBox.left) * wordProgress
        } else {
            startBox.left + (endBox.right - startBox.left) * wordProgress
        }
        return WipeSplit(lineIndex = startLine, splitX = splitX, isRtl = isRtl)
    }

    val charSpan = (active.endOffset - active.startOffset).coerceAtLeast(1)
    val charPos = active.startOffset + charSpan * wordProgress
    val charIdx = charPos.toInt().coerceIn(startChar, endChar)
    val charFrac = (charPos - charIdx).coerceIn(0f, 1f)
    val charBox = layoutResult.getBoundingBox(charIdx)
    val charLine = layoutResult.getLineForOffset(charIdx)
    val charIsRtl = layoutResult.getParagraphDirection(charLine) == ResolvedTextDirection.Rtl
    val splitX = if (charIsRtl) {
        charBox.right - (charBox.right - charBox.left) * charFrac
    } else {
        charBox.left + (charBox.right - charBox.left) * charFrac
    }
    return WipeSplit(lineIndex = charLine, splitX = splitX, isRtl = charIsRtl)
}

private fun resolveLineWipeSplit(
    progress: Float,
    layoutResult: TextLayoutResult
): WipeSplit {
    val lineCount = layoutResult.lineCount
    var totalWidth = 0f
    val lineWidths = FloatArray(lineCount)
    for (i in 0 until lineCount) {
        val w = abs(layoutResult.getLineRight(i) - layoutResult.getLineLeft(i))
        lineWidths[i] = w
        totalWidth += w
    }

    val targetWidth = progress * totalWidth
    var accumulatedWidth = 0f
    var currentLine = (lineCount - 1).coerceAtLeast(0)
    var lineProgress = 1f

    for (i in 0 until lineCount) {
        val w = lineWidths[i]
        if (accumulatedWidth + w >= targetWidth || i == lineCount - 1) {
            currentLine = i
            lineProgress = if (w > 0f) ((targetWidth - accumulatedWidth) / w).coerceIn(0f, 1f) else 1f
            break
        }
        accumulatedWidth += w
    }

    val isRtl = layoutResult.getParagraphDirection(currentLine) == ResolvedTextDirection.Rtl
    val currentLeft = layoutResult.getLineLeft(currentLine)
    val currentRight = layoutResult.getLineRight(currentLine)
    val splitX = if (isRtl) {
        currentRight - (currentRight - currentLeft) * lineProgress
    } else {
        currentLeft + (currentRight - currentLeft) * lineProgress
    }
    return WipeSplit(lineIndex = currentLine, splitX = splitX, isRtl = isRtl)
}

/**
 * Builds an AnnotatedString highlighting words word-by-word according to song playback time.
 */
fun buildWordSyncedAnnotatedString(
    line: Lyrics.Line,
    currentSongTime: Long,
    primaryColor: Color,
    dimColor: Color
): androidx.compose.ui.text.AnnotatedString {
    val words = line.words
    if (words.isNullOrEmpty()) {
        return androidx.compose.ui.text.AnnotatedString(line.text)
    }

    val directConcat = words.joinToString("") { it.text }
    if (directConcat == line.text) {
        return buildAnnotatedString {
            words.forEach { word ->
                val isSung = currentSongTime >= word.startMs
                val color = if (isSung) primaryColor else dimColor
                withStyle(
                    SpanStyle(
                        color = color
                    )
                ) {
                    append(word.text)
                }
            }
        }
    }

    val spaceConcat = words.joinToString(" ") { it.text.trim() }
    if (spaceConcat == line.text.trim()) {
        return buildAnnotatedString {
            words.forEachIndexed { i, word ->
                val isSung = currentSongTime >= word.startMs
                val color = if (isSung) primaryColor else dimColor
                withStyle(
                    SpanStyle(
                        color = color
                    )
                ) {
                    append(word.text.trim())
                    if (i < words.lastIndex) {
                        append(" ")
                    }
                }
            }
        }
    }

    return buildAnnotatedString {
        var textCursor = 0
        words.forEach { word ->
            val isSung = currentSongTime >= word.startMs
            val color = if (isSung) primaryColor else dimColor
            val trimmedWord = word.text.trim()
            val matchIdx = line.text.indexOf(trimmedWord, startIndex = textCursor, ignoreCase = true)
            if (matchIdx >= 0) {
                if (matchIdx > textCursor) {
                    append(line.text.substring(textCursor, matchIdx))
                }
                withStyle(
                    SpanStyle(
                        color = color
                    )
                ) {
                    append(line.text.substring(matchIdx, matchIdx + trimmedWord.length))
                }
                textCursor = matchIdx + trimmedWord.length
            } else {
                withStyle(
                    SpanStyle(
                        color = color
                    )
                ) {
                    append(word.text)
                }
            }
        }
        if (textCursor < line.text.length) {
            append(line.text.substring(textCursor))
        }
    }
}

@Composable
fun SyncedLyricsView(
    lines: List<Lyrics.Line>,
    listState: LazyListState,
    trackStartTime: Long,
    syncOffsetMs: Long,
    getCurrentPosition: () -> Long,
    providerInfo: LyricsProviderInfo? = null,
    hasWordSync: Boolean = false,
    isPlaying: Boolean = true,
    playbackSpeed: Float = 1.0f,
    onOpenOptions: (() -> Unit)? = null,
    lineStyle: TextStyle = MaterialTheme.typography.headlineMedium,
    lineAlign: TextAlign = TextAlign.Start,
    bottomPadding: Dp = 160.dp
) {
    val currentTimeMsState = remember { mutableLongStateOf(0L) }
    var activeIndex by remember(trackStartTime) { mutableIntStateOf(0) }

    // Lyrics can be replaced mid-song when a better version arrives: hide the swap behind a short
    // fade and open the new lines at the one being sung. A new song simply starts at the top.
    val contentAlpha = remember { Animatable(1f) }
    var shownLines by remember { mutableStateOf(lines) }
    LaunchedEffect(lines, trackStartTime) {
        val isReplacement = shownLines !== lines
        shownLines = lines
        if (isReplacement) contentAlpha.snapTo(0f)

        val songTime = getCurrentPosition() - trackStartTime + syncOffsetMs
        val index = lines.indexOfLast { songTime >= it.timestampMs }.coerceAtLeast(0)
        activeIndex = index
        if (index == 0) {
            listState.scrollToItem(0)
        } else {
            listState.scrollToItem(index, scrollOffset = -(listState.layoutInfo.viewportSize.height / 2))
        }

        if (isReplacement) {
            contentAlpha.animateTo(1f, tween(durationMillis = 400))
        }
    }

    val awake = LocalPlayerAwake.current
    LaunchedEffect(lines, trackStartTime, isPlaying, playbackSpeed) {
        var lastRawPos = getCurrentPosition()
        currentTimeMsState.longValue = lastRawPos - trackStartTime

        if (!isPlaying) {
            while (true) {
                awake.awaitAwake()
                val rawPos = getCurrentPosition()
                if (rawPos != lastRawPos) {
                    lastRawPos = rawPos
                    currentTimeMsState.longValue = rawPos - trackStartTime
                }
                delay(50)
            }
        } else {
            val speed = playbackSpeed.coerceAtLeast(0.1f)
            var smoothedPosMs = lastRawPos.toDouble()
            var prevNanos = System.nanoTime()
            while (true) {
                awake.awaitAwake()
                delay(16)
                val nowNanos = System.nanoTime()
                val dtMs = ((nowNanos - prevNanos) / 1_000_000.0).coerceIn(0.0, 50.0)
                prevNanos = nowNanos

                val rawPos = getCurrentPosition()
                val isSeekJump = abs(rawPos - smoothedPosMs) > 250.0 || rawPos < lastRawPos - 50L
                val upperBound = rawPos + 80.0
                smoothedPosMs = when {
                    isSeekJump -> rawPos.toDouble()
                    smoothedPosMs >= upperBound -> smoothedPosMs
                    else -> {
                        val advanced = smoothedPosMs + dtMs * speed
                        val locked = advanced + (rawPos - advanced) * 0.12
                        locked.coerceIn(smoothedPosMs, upperBound)
                    }
                }
                lastRawPos = rawPos
                currentTimeMsState.longValue = smoothedPosMs.toLong() - trackStartTime
            }
        }
    }

    val derivedIndex by remember(lines, syncOffsetMs) {
        derivedStateOf {
            val adjustedTime = currentTimeMsState.longValue + syncOffsetMs
            val idx = lines.indexOfLast { adjustedTime >= it.timestampMs }
            if (idx >= 0) idx else 0
        }
    }

    LaunchedEffect(derivedIndex) {
        activeIndex = derivedIndex
        if (!listState.isScrollInProgress) {
            val layoutInfo = listState.layoutInfo
            val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
            val itemInfo = layoutInfo.visibleItemsInfo.find { it.index == activeIndex }
            
            if (itemInfo != null) {
                val center = layoutInfo.viewportStartOffset + (viewportHeight / 2)
                val itemCenter = itemInfo.offset + (itemInfo.size / 2)
                val distance = itemCenter - center
                listState.animateScrollBy(
                    value = distance.toFloat(),
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = 800,
                        easing = androidx.compose.animation.core.LinearOutSlowInEasing
                    )
                )
            } else {
                listState.animateScrollToItem(
                    index = activeIndex,
                    scrollOffset = -(viewportHeight / 2)
                )
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = contentAlpha.value }
            .padding(horizontal = 24.dp),
        contentPadding = PaddingValues(top = 48.dp, bottom = bottomPadding)
    ) {
        items(count = lines.size, key = { index -> "${lines[index].timestampMs}_$index" }) { index ->
            val isActive = index == activeIndex
            val line = lines[index]
            
            val primaryColor = MaterialTheme.colorScheme.primary
            val dimColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)

            val nextTimestampMs = lines.getOrNull(index + 1)?.timestampMs
            val background = remember(line) { line.backgroundLine() }
            val backgroundStyle = remember(lineStyle) { lineStyle.forBackgroundVocals() }

            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                if (isActive) {
                    WipeLyricText(
                        line = line,
                        nextTimestampMs = nextTimestampMs,
                        songTimeMs = { currentTimeMsState.longValue + syncOffsetMs },
                        style = lineStyle,
                        fontWeight = FontWeight.Bold,
                        textAlign = lineAlign,
                        filledColor = primaryColor,
                        unfilledColor = dimColor
                    )
                } else {
                    Text(
                        text = line.text.ifBlank { "♪" },
                        style = lineStyle,
                        fontWeight = FontWeight.SemiBold,
                        color = dimColor,
                        textAlign = lineAlign,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                // Backing vocals: their own smaller, dimmer line under the main one, highlighted on
                // their own timing while the line is active.
                if (background != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    if (isActive) {
                        WipeLyricText(
                            line = background,
                            nextTimestampMs = background.endMs,
                            songTimeMs = { currentTimeMsState.longValue + syncOffsetMs },
                            style = backgroundStyle,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = lineAlign,
                            filledColor = primaryColor.copy(alpha = primaryColor.alpha * 0.75f),
                            unfilledColor = dimColor.copy(alpha = dimColor.alpha * 0.7f)
                        )
                    } else {
                        Text(
                            text = background.text,
                            style = backgroundStyle,
                            fontWeight = FontWeight.Medium,
                            color = dimColor.copy(alpha = dimColor.alpha * 0.7f),
                            textAlign = lineAlign,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        item {
            LyricsProviderFooter(
                providerInfo = providerInfo,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 32.dp, bottom = 16.dp)
            )
        }
    }
}

/** A lyric line whose sung part fills with [filledColor] word by word (or as a sweep without word timing). */
@Composable
private fun WipeLyricText(
    line: Lyrics.Line,
    nextTimestampMs: Long?,
    songTimeMs: () -> Long,
    style: TextStyle,
    fontWeight: FontWeight,
    textAlign: TextAlign,
    filledColor: Color,
    unfilledColor: Color
) {
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val displayText = line.text.ifBlank { "♪" }
    val wordRanges = remember(line, nextTimestampMs) {
        resolveWordRanges(line, nextTimestampMs)
    }
    val primaryColor = filledColor
    val dimColor = unfilledColor

    Text(
        text = displayText,
        style = style,
        fontWeight = fontWeight,
        color = Color.Black, // Fully opaque mask so SrcIn preserves the primary color's alpha!
        textAlign = textAlign,
        onTextLayout = { textLayoutResult = it },
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent() // Draw the opaque black text mask
                val currentSongTime = songTimeMs()
                val hasWords = wordRanges.isNotEmpty()
                val isBeforeStart = if (hasWords) {
                    currentSongTime < wordRanges.first().startMs
                } else {
                    line.sungFraction(currentSongTime, nextTimestampMs) <= 0f
                }

                if (isBeforeStart) {
                    drawRect(color = dimColor, blendMode = BlendMode.SrcIn)
                } else if (hasWords && currentSongTime >= wordRanges.last().endMs) {
                    drawRect(color = primaryColor, blendMode = BlendMode.SrcIn)
                } else {
                    val layoutResult = textLayoutResult ?: return@drawWithContent
                    val lineCount = layoutResult.lineCount
                    val split = if (hasWords) {
                        resolveWordWipeSplit(wordRanges, currentSongTime, layoutResult, displayText.length)
                    } else {
                        null
                    } ?: resolveLineWipeSplit(
                        progress = line.sungFraction(currentSongTime, nextTimestampMs),
                        layoutResult = layoutResult
                    )

                    val currentLine = split.lineIndex.coerceIn(0, lineCount - 1)
                    val currentLeft = layoutResult.getLineLeft(currentLine)
                    val currentRight = layoutResult.getLineRight(currentLine)
                    val clampedSplitX = split.splitX.coerceIn(currentLeft, currentRight)

                    val filledPath = Path().apply {
                        for (i in 0 until currentLine) {
                            addRect(
                                Rect(
                                    layoutResult.getLineLeft(i), layoutResult.getLineTop(i),
                                    layoutResult.getLineRight(i), layoutResult.getLineBottom(i)
                                )
                            )
                        }
                        if (split.isRtl) {
                            addRect(
                                Rect(
                                    clampedSplitX, layoutResult.getLineTop(currentLine),
                                    currentRight, layoutResult.getLineBottom(currentLine)
                                )
                            )
                        } else {
                            addRect(
                                Rect(
                                    currentLeft, layoutResult.getLineTop(currentLine),
                                    clampedSplitX, layoutResult.getLineBottom(currentLine)
                                )
                            )
                        }
                    }

                    val unfilledPath = Path().apply {
                        if (split.isRtl) {
                            addRect(
                                Rect(
                                    currentLeft, layoutResult.getLineTop(currentLine),
                                    clampedSplitX, layoutResult.getLineBottom(currentLine)
                                )
                            )
                        } else {
                            addRect(
                                Rect(
                                    clampedSplitX, layoutResult.getLineTop(currentLine),
                                    currentRight, layoutResult.getLineBottom(currentLine)
                                )
                            )
                        }
                        for (i in (currentLine + 1) until lineCount) {
                            addRect(
                                Rect(
                                    layoutResult.getLineLeft(i), layoutResult.getLineTop(i),
                                    layoutResult.getLineRight(i), layoutResult.getLineBottom(i)
                                )
                            )
                        }
                    }

                    clipPath(filledPath) {
                        drawRect(color = primaryColor, blendMode = BlendMode.SrcIn)
                    }
                    clipPath(unfilledPath) {
                        drawRect(color = dimColor, blendMode = BlendMode.SrcIn)
                    }
                }
            }
    )
}

private fun TextStyle.forBackgroundVocals(): TextStyle = copy(
    fontSize = if (fontSize.isSpecified) fontSize * 0.7f else fontSize,
    lineHeight = if (lineHeight.isSpecified) lineHeight * 0.7f else lineHeight
)

val ALL_AVAILABLE_PROVIDERS = listOf(
    LyricsProviderInfo("lyricsplus", "LyricsPlus"),
    LyricsProviderInfo("lrclib", "LRCLIB"),
    LyricsProviderInfo("kugou", "KuGou"),
    LyricsProviderInfo("betterlyrics", "Better Lyrics"),
    LyricsProviderInfo("unison", "Unison"),
    LyricsProviderInfo("lrcred", "lrc.red")
)

private val groupTopShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
private val groupMiddleShape = RoundedCornerShape(4.dp)
private val groupBottomShape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
private val groupSingleShape = RoundedCornerShape(20.dp)

private fun lyricsGroupShape(index: Int, count: Int): Shape = when {
    count == 1 -> groupSingleShape
    index == 0 -> groupTopShape
    index == count - 1 -> groupBottomShape
    else -> groupMiddleShape
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsOptionsBottomSheet(
    onDismissRequest: () -> Unit,
    currentTrackTitle: String,
    currentArtistName: String?,
    streamTrackTitle: String?,
    streamArtistName: String?,
    allCandidates: List<Lyrics>,
    selectedProviderId: String?,
    activeLyrics: Lyrics?,
    onSearch: (String, String?) -> Unit,
    onSelectProvider: (String?) -> Unit,
    onResetToTrack: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var trackTitleInput by rememberSaveable(streamTrackTitle) { mutableStateOf(currentTrackTitle) }
    var artistInput by rememberSaveable(streamTrackTitle) { mutableStateOf(currentArtistName.orEmpty()) }
    val coroutineScope = rememberCoroutineScope()

    fun dismissWithAction(action: () -> Unit) {
        action()
        coroutineScope.launch {
            sheetState.hide()
            onDismissRequest()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.lyrics_options_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismissRequest) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_close)
                    )
                }
            }

            TextField(
                value = trackTitleInput,
                onValueChange = { trackTitleInput = it },
                label = { Text(stringResource(R.string.lyrics_track_title)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = androidx.compose.ui.text.input.ImeAction.Next
                ),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )

            TextField(
                value = artistInput,
                onValueChange = { artistInput = it },
                label = { Text(stringResource(R.string.lyrics_artist_name)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = androidx.compose.ui.text.input.ImeAction.Search
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                    onSearch = {
                        if (trackTitleInput.isNotBlank()) {
                            dismissWithAction {
                                onSearch(trackTitleInput, artistInput.takeIf { it.isNotBlank() })
                            }
                        }
                    }
                ),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        trackTitleInput = streamTrackTitle.orEmpty()
                        artistInput = streamArtistName.orEmpty()
                        dismissWithAction {
                            onResetToTrack()
                        }
                    }
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.lyrics_reset_action))
                }

                Button(
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (trackTitleInput.isNotBlank()) {
                            dismissWithAction {
                                onSearch(trackTitleInput, artistInput.takeIf { it.isNotBlank() })
                            }
                        }
                    },
                    enabled = trackTitleInput.isNotBlank()
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.lyrics_search_action))
                }
            }

            val isAutoSelected = selectedProviderId == null || selectedProviderId.equals("auto", ignoreCase = true)

            val autoChosenLyrics = remember(allCandidates, activeLyrics) {
                allCandidates
                    .filter { it.hasWordSync || !it.syncedLyrics.isNullOrEmpty() || !it.plainLyrics.isNullOrBlank() }
                    .minWithOrNull(
                        compareBy(
                            { candidate ->
                                when {
                                    candidate.hasWordSync -> 0
                                    !candidate.syncedLyrics.isNullOrEmpty() -> 1
                                    else -> 2
                                }
                            },
                            { candidate ->
                                val idx = ALL_AVAILABLE_PROVIDERS.indexOfFirst {
                                    it.id.equals(candidate.providerInfo.id, ignoreCase = true)
                                }
                                if (idx >= 0) idx else Int.MAX_VALUE
                            }
                        )
                    ) ?: allCandidates.firstOrNull() ?: activeLyrics
            }

            val autoProviderName = autoChosenLyrics?.providerInfo?.displayName
            val autoSyncType = when {
                autoChosenLyrics?.hasWordSync == true -> stringResource(R.string.lyrics_word_synced)
                autoChosenLyrics?.syncedLyrics?.isNotEmpty() == true -> stringResource(R.string.lyrics_line_synced)
                autoChosenLyrics != null -> stringResource(R.string.lyrics_plain)
                else -> null
            }
            val autoSubtitle = if (autoProviderName != null && autoSyncType != null) {
                "$autoProviderName • $autoSyncType"
            } else {
                stringResource(R.string.lyrics_provider_auto_subtitle)
            }

            // Auto Option (Standalone Card - NOT a list item)
            Surface(
                onClick = {
                    onSelectProvider(null)
                },
                shape = groupSingleShape,
                color = if (isAutoSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                contentColor = if (isAutoSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.lyrics_provider_auto),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = autoSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isAutoSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Providers Grouped List
            val providerCount = ALL_AVAILABLE_PROVIDERS.size
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                ALL_AVAILABLE_PROVIDERS.forEachIndexed { idx, provider ->
                    val itemShape = lyricsGroupShape(idx, providerCount)
                    val matching = allCandidates.firstOrNull { it.providerInfo.id.equals(provider.id, ignoreCase = true) }
                    val isSelected = if (isAutoSelected) {
                        provider.id.equals(autoChosenLyrics?.providerInfo?.id, ignoreCase = true)
                    } else {
                        selectedProviderId.equals(provider.id, ignoreCase = true)
                    }
                    val isAvailable = matching != null

                    Surface(
                        onClick = {
                            if (isAvailable) {
                                if (!isAutoSelected && selectedProviderId.equals(provider.id, ignoreCase = true)) {
                                    onSelectProvider(null)
                                } else {
                                    onSelectProvider(provider.id)
                                }
                            }
                        },
                        enabled = isAvailable,
                        shape = itemShape,
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (!isAvailable) Modifier.alpha(0.5f) else Modifier)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = provider.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )

                            if (matching != null) {
                                val badgeText = when {
                                    matching.hasWordSync -> stringResource(R.string.lyrics_word_synced)
                                    !matching.syncedLyrics.isNullOrEmpty() -> stringResource(R.string.lyrics_line_synced)
                                    else -> stringResource(R.string.lyrics_plain)
                                }
                                val badgeColor = when {
                                    isSelected -> MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f)
                                    matching.hasWordSync -> MaterialTheme.colorScheme.primaryContainer
                                    !matching.syncedLyrics.isNullOrEmpty() -> MaterialTheme.colorScheme.secondaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = badgeColor
                                ) {
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.lyrics_provider_not_found),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
