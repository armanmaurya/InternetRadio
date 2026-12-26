package com.armanmaurya.internetradio.data.sync

import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The timing rules of [StationSyncScheduler], apart from Android. */
internal class StationSyncTiming(
    private val repository: StationSyncRepository,
    private val now: () -> Long = System::currentTimeMillis,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic
) {
    /** When syncing may be tried again after a server error, or null when nothing is holding it back. */
    private val retryAt = MutableStateFlow<ComparableTimeMark?>(null)
    private var serverErrors = 0

    @OptIn(FlowPreview::class)
    suspend fun run(onScreen: StateFlow<Boolean>, libraryChanges: Flow<*>, networkAvailable: Flow<Unit>) {
        repository.state.map { it is StationSyncState.On }.distinctUntilChanged().collectLatest { on ->
            retryAt.value = null
            serverErrors = 0
            if (!on) return@collectLatest
            coroutineScope {
                launch {
                    onScreen.collectLatest { visible ->
                        // Leaving the app sends what changed at once, as it may be killed any time.
                        sync(onlyIfChanged = !visible || syncedRecently())
                        if (visible) keepUpToDate()
                    }
                }
                launch {
                    libraryChanges.debounce(AFTER_CHANGE).collect { sync(onlyIfChanged = true) }
                }
                launch {
                    networkAvailable.collect {
                        if (state()?.error == CloudError.Offline) sync(onlyIfChanged = !onScreen.value)
                    }
                }
            }
        }
    }

    /** Syncs every [EVERY], or after a server error as soon as it may be tried again. */
    private suspend fun keepUpToDate() {
        retryAt.collectLatest { mark ->
            var wait = mark?.let { -it.elapsedNow() } ?: EVERY
            while (true) {
                delay(wait)
                sync()
                wait = EVERY
            }
        }
    }

    /** Leaving the app doesn't cut a running sync short: the answer would be lost and asked for again. */
    private suspend fun sync(onlyIfChanged: Boolean = false) = withContext(NonCancellable) {
        // The error is gone if the user synced by hand meanwhile.
        val held = retryAt.value?.hasNotPassedNow() == true && state()?.error != null
        if (!held) retryAt.value = retryAfter(repository.sync(onlyIfChanged))
    }

    private fun retryAfter(result: StationSyncResult): ComparableTimeMark? {
        val error = (result as? StationSyncResult.Failed)?.error
        val asked = when (error) {
            is CloudError.TooManyRequests -> error.retryAfterSeconds.toLong().seconds
            CloudError.Server -> 0.seconds
            else -> {
                serverErrors = 0
                return null
            }
        }
        val wait = AFTER_ERRORS[serverErrors.coerceAtMost(AFTER_ERRORS.lastIndex)]
        serverErrors++
        return timeSource.markNow() + maxOf(asked, wait)
    }

    private suspend fun syncedRecently(): Boolean {
        val lastSyncedAt = state()?.lastSyncedAt ?: return false
        return (now() - lastSyncedAt).milliseconds in 0.seconds..RECENTLY
    }

    private suspend fun state() = repository.state.first() as? StationSyncState.On

    private companion object {
        val AFTER_CHANGE = 10.seconds
        val EVERY = 15.minutes
        val RECENTLY = 2.minutes
        val AFTER_ERRORS = listOf(1.minutes, 5.minutes, 15.minutes)
    }
}
