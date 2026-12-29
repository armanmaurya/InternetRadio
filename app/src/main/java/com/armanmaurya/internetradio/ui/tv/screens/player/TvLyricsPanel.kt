package com.armanmaurya.internetradio.ui.tv.screens.player

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.lyrics.model.Lyrics
import com.armanmaurya.internetradio.ui.shared.lyrics.LyricsDisplayState
import com.armanmaurya.internetradio.ui.shared.lyrics.WipeLyricText
import com.armanmaurya.internetradio.ui.shared.lyrics.canSync
import com.armanmaurya.internetradio.ui.shared.lyrics.isWordSynced
import com.armanmaurya.internetradio.ui.shared.lyrics.lyricsSyncLabel
import com.armanmaurya.internetradio.ui.shared.lyrics.rememberSyncedLyricsPlayback
import com.armanmaurya.internetradio.ui.shared.lyrics.resolveLyricsDisplayState
import com.armanmaurya.internetradio.ui.shared.viewmodels.PlayerViewModel.LyricsUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val OFFSET_STEP_MS = 500L

/**
 * Lyrics area for the TV player. Synced lyrics follow playback and keep the current line centred;
 * both kinds can be focused and scrolled with Up/Down (synced ones go back to following shortly after).
 */
@Composable
fun TvLyricsPanel(
    lyricsUiState: LyricsUiState,
    trackStartTime: Long?,
    syncOffsetMs: Long,
    isPlaying: Boolean,
    getCurrentPosition: () -> Long,
    onSyncOffsetChange: (Long) -> Unit,
    onOpenLyricsOptions: () -> Unit = {},
    lyricsOptionsFocusRequester: FocusRequester? = null,
    controlBarFocusRequester: FocusRequester? = null,
    onLyricsFocusChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var isSyncEnabled by rememberSaveable { mutableStateOf(true) }
    val canSync = lyricsUiState.canSync(trackStartTime)
    val isCurrentlySynced = canSync && isSyncEnabled
    val displayState = remember(lyricsUiState, trackStartTime, isSyncEnabled) {
        resolveLyricsDisplayState(lyricsUiState, trackStartTime, isSyncEnabled)
    }

    Column(modifier = modifier) {
        AnimatedContent(
            targetState = displayState,
            transitionSpec = {
                (fadeIn(tween(350)) + slideInVertically(tween(350)) { height -> height / 16 })
                    .togetherWith(fadeOut(tween(200)))
            },
            label = "lyricsDisplayTransition",
            // Better lyrics for the same song update the shown view in place instead of rebuilding it.
            contentKey = { state -> state::class },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .fadingEdges()
        ) { state ->
            when (state) {
                is LyricsDisplayState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator()
                }
                is LyricsDisplayState.Synced -> SyncedLyrics(
                    lines = state.lines,
                    trackStartTime = trackStartTime ?: 0L,
                    syncOffsetMs = syncOffsetMs,
                    isPlaying = isPlaying,
                    getCurrentPosition = getCurrentPosition,
                    providerCredit = providerCredit(state.lyrics, isSynced = true),
                    controlBarFocusRequester = controlBarFocusRequester,
                    onFocusChange = onLyricsFocusChange
                )
                is LyricsDisplayState.Plain -> PlainLyrics(
                    lyrics = state.plain,
                    providerCredit = providerCredit(state.lyrics, isSynced = false),
                    controlBarFocusRequester = controlBarFocusRequester,
                    onFocusChange = onLyricsFocusChange
                )
                is LyricsDisplayState.Error -> LyricsMessage(R.string.error_something_went_wrong)
                is LyricsDisplayState.NotAvailable -> LyricsMessage(R.string.player_lyrics_not_available)
            }
        }

        if (lyricsUiState !is LyricsUiState.Loading) {
            val iconColors = IconButtonDefaults.colors(
                containerColor = Color.White.copy(alpha = 0.12f),
                contentColor = Color.White,
                focusedContainerColor = Color.White,
                focusedContentColor = Color.Black
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onOpenLyricsOptions,
                    colors = iconColors,
                    modifier = Modifier
                        .size(36.dp)
                        .then(if (lyricsOptionsFocusRequester != null) Modifier.focusRequester(lyricsOptionsFocusRequester) else Modifier)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = stringResource(R.string.lyrics_options_title),
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (canSync) {
                    SyncControls(
                        isSynced = isCurrentlySynced,
                        isWordSynced = lyricsUiState.isWordSynced,
                        syncOffsetMs = syncOffsetMs,
                        onToggleSync = { isSyncEnabled = !isSyncEnabled },
                        onSyncOffsetChange = onSyncOffsetChange
                    )
                }
            }
        }
    }
}

@Composable
private fun providerCredit(lyrics: Lyrics?, isSynced: Boolean): String {
    val providerName = lyrics?.providerInfo?.displayName ?: stringResource(R.string.lyrics_provider_lrclib)
    val syncType = when {
        !isSynced -> ""
        lyrics?.hasWordSync == true -> " • " + stringResource(R.string.lyrics_word_synced)
        else -> " • " + stringResource(R.string.lyrics_line_synced)
    }
    return stringResource(R.string.lyrics_powered_by).trimEnd() + " " + providerName + syncType
}

@Composable
private fun LyricsMessage(@StringRes textRes: Int) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(textRes),
            style = MaterialTheme.typography.titleLarge,
            color = Color.White.copy(alpha = 0.6f)
        )
    }
}

/** Switches between synced and plain lyrics, with the timing buttons on either side while synced. */
@Composable
private fun SyncControls(
    isSynced: Boolean,
    isWordSynced: Boolean,
    syncOffsetMs: Long,
    onToggleSync: () -> Unit,
    onSyncOffsetChange: (Long) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(
            visible = isSynced,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally()
        ) {
            OffsetButton(
                icon = Icons.Default.Remove,
                contentDescription = stringResource(R.string.player_cd_delay_lyrics),
                onClick = { onSyncOffsetChange(syncOffsetMs - OFFSET_STEP_MS) },
                modifier = Modifier.padding(end = 12.dp)
            )
        }
        Button(
            onClick = onToggleSync,
            colors = ButtonDefaults.colors(
                containerColor = Color.White.copy(alpha = 0.12f),
                contentColor = Color.White,
                focusedContainerColor = Color.White,
                focusedContentColor = Color.Black
            ),
            shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.height(36.dp)
        ) {
            Text(
                text = lyricsSyncLabel(isSynced, isWordSynced, syncOffsetMs),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
        }
        AnimatedVisibility(
            visible = isSynced,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally()
        ) {
            OffsetButton(
                icon = Icons.Default.Add,
                contentDescription = stringResource(R.string.player_cd_fast_forward_lyrics),
                onClick = { onSyncOffsetChange(syncOffsetMs + OFFSET_STEP_MS) },
                modifier = Modifier.padding(start = 12.dp)
            )
        }
    }
}

@Composable
private fun OffsetButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.12f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black
        ),
        modifier = modifier.size(36.dp)
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SyncedLyrics(
    lines: List<Lyrics.Line>,
    trackStartTime: Long,
    syncOffsetMs: Long,
    isPlaying: Boolean,
    getCurrentPosition: () -> Long,
    providerCredit: String?,
    controlBarFocusRequester: FocusRequester?,
    onFocusChange: (Boolean) -> Unit
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val stepPx = with(LocalDensity.current) { 120.dp.toPx() }
    var isFocused by remember { mutableStateOf(false) }
    // Up while focused lets you peek at past lyrics; following pauses until reset or focus leaves.
    var lastManualScrollAt by remember { mutableLongStateOf(0L) }
    var isFollowPaused by remember { mutableStateOf(false) }
    LaunchedEffect(lastManualScrollAt, isFocused) {
        if (!isFocused || lastManualScrollAt == 0L) {
            isFollowPaused = false
            return@LaunchedEffect
        }
        isFollowPaused = true
        delay(MANUAL_SCROLL_HOLD_MS)
        isFollowPaused = false
    }

    val playback = rememberSyncedLyricsPlayback(
        lines = lines,
        listState = listState,
        trackStartTime = trackStartTime,
        syncOffsetMs = syncOffsetMs,
        isPlaying = isPlaying,
        playbackSpeed = 1f,
        getCurrentPosition = getCurrentPosition,
        isFollowPaused = isFollowPaused,
        yieldToScroll = false
    )
    val activeIndex = playback.activeIndex

    LazyColumn(
        state = listState,
        userScrollEnabled = false,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = playback.contentAlpha() }
            .onFocusChanged {
                isFocused = it.isFocused
                onFocusChange(it.isFocused)
                if (!it.isFocused) {
                    lastManualScrollAt = 0L
                    isFollowPaused = false
                }
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                if (event.key == Key.DirectionLeft) {
                    try {
                        controlBarFocusRequester?.requestFocus()
                    } catch (_: Exception) {
                    }
                    return@onKeyEvent true
                }
                if (event.key == Key.DirectionDown) {
                    if (!isFollowPaused) {
                        // Following the song normally: move focus directly to footer controls!
                        return@onKeyEvent false
                    }
                    // User scrolled up into past lyrics. Scroll back down toward active line.
                    val info = listState.layoutInfo
                    val item = info.visibleItemsInfo.firstOrNull { it.index == activeIndex }
                    if (item != null) {
                        isFollowPaused = false
                        lastManualScrollAt = 0L
                        return@onKeyEvent false
                    }
                    lastManualScrollAt = System.currentTimeMillis()
                    scope.launch { listState.animateScrollBy(stepPx) }
                    return@onKeyEvent true
                }
                if (event.key == Key.DirectionUp) {
                    if (!listState.canScrollBackward) return@onKeyEvent false
                    lastManualScrollAt = System.currentTimeMillis()
                    isFollowPaused = true
                    scope.launch { listState.animateScrollBy(-stepPx) }
                    return@onKeyEvent true
                }
                false
            }
            .focusable(),
        contentPadding = PaddingValues(vertical = 160.dp)
    ) {
        itemsIndexed(lines) { index, line ->
            val isActive = index == activeIndex
            val upcomingColor = Color.White.copy(alpha = if (isFocused) 0.7f else 0.5f)
            val color by animateColorAsState(
                targetValue = when {
                    isActive -> Color.White
                    index < activeIndex -> Color.White.copy(alpha = if (isFocused) 0.55f else 0.35f)
                    else -> upcomingColor
                },
                animationSpec = tween(400),
                label = "lyricColor"
            )
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                if (isActive) {
                    WipeLyricText(
                        line = line,
                        nextTimestampMs = lines.getOrNull(index + 1)?.timestampMs,
                        songTimeMs = playback.songTimeMs,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Start,
                        filledColor = Color.White,
                        unfilledColor = upcomingColor
                    )
                } else {
                    Text(
                        text = line.text.ifBlank { "♪" },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = color,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                // Backing vocals: a smaller, dimmer line of their own, lit on their own timing.
                val background = remember(line) { line.backgroundLine() }
                if (background != null) {
                    Spacer(Modifier.height(4.dp))
                    if (isActive) {
                        WipeLyricText(
                            line = background,
                            nextTimestampMs = background.endMs,
                            songTimeMs = playback.songTimeMs,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Start,
                            filledColor = Color.White.copy(alpha = 0.8f),
                            unfilledColor = upcomingColor.copy(alpha = upcomingColor.alpha * 0.7f)
                        )
                    } else {
                        Text(
                            text = background.text,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = color.copy(alpha = color.alpha * 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        if (providerCredit != null) {
            item(key = "lyrics_credit") {
                Text(
                    text = providerCredit,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.padding(top = 28.dp, bottom = 48.dp)
                )
            }
        }
    }
}

@Composable
private fun PlainLyrics(
    lyrics: String,
    providerCredit: String?,
    controlBarFocusRequester: FocusRequester?,
    onFocusChange: (Boolean) -> Unit
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val stepPx = with(LocalDensity.current) { 120.dp.toPx() }
    var isFocused by remember { mutableStateOf(false) }
    // Focus is shown by brightening the text and revealing a scroll indicator, not a frame.
    val textAlpha by animateFloatAsState(if (isFocused) 1f else 0.75f, tween(250), label = "lyricsAlpha")
    val indicatorAlpha by animateFloatAsState(
        if (isFocused && scrollState.maxValue > 0) 1f else 0f, tween(250), label = "indicatorAlpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onFocusChanged {
                isFocused = it.isFocused
                onFocusChange(it.isFocused)
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                if (event.key == Key.DirectionLeft) {
                    try {
                        controlBarFocusRequester?.requestFocus()
                    } catch (_: Exception) {
                    }
                    return@onKeyEvent true
                }
                when (event.key) {
                    Key.DirectionDown -> {
                        if (!scrollState.canScrollForward) return@onKeyEvent false
                        scope.launch { scrollState.animateScrollBy(stepPx) }
                        true
                    }
                    Key.DirectionUp -> {
                        if (!scrollState.canScrollBackward) return@onKeyEvent false
                        scope.launch { scrollState.animateScrollBy(-stepPx) }
                        true
                    }
                    else -> false
                }
            }
            .focusable()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState, enabled = false)
                .padding(end = 24.dp, top = 48.dp, bottom = 48.dp)
        ) {
            Text(
                text = lyrics,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = textAlpha)
            )
            if (providerCredit != null) {
                Spacer(Modifier.height(32.dp))
                Text(
                    text = providerCredit,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.45f)
                )
            }
        }

        // Thin scroll indicator on the right edge, shown only while focused.
        BoxWithConstraints(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight(0.7f)
                .width(4.dp)
                .graphicsLayer { alpha = indicatorAlpha }
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.15f))
        ) {
            val viewport = scrollState.viewportSize.toFloat()
            val total = viewport + scrollState.maxValue
            val thumbFraction = if (total > 0f) (viewport / total).coerceIn(0.1f, 1f) else 1f
            val progress = if (scrollState.maxValue > 0) scrollState.value.toFloat() / scrollState.maxValue else 0f
            val thumbHeight = maxHeight * thumbFraction
            Box(
                modifier = Modifier
                    .offset(y = (maxHeight - thumbHeight) * progress)
                    .fillMaxWidth()
                    .height(thumbHeight)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.8f))
            )
        }
    }
}

private const val MANUAL_SCROLL_HOLD_MS = 4_000L

/** Fades the top and bottom of the lyrics so lines slide in and out softly. */
private fun Modifier.fadingEdges(): Modifier = this
    .graphicsLayer { alpha = 0.99f }
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                0.15f to Color.Black,
                0.85f to Color.Black,
                1f to Color.Transparent
            ),
            blendMode = BlendMode.DstIn
        )
    }
