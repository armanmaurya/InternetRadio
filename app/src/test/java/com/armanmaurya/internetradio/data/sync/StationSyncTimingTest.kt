package com.armanmaurya.internetradio.data.sync

import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.ConflictChoice
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class StationSyncTimingTest {

    private val onScreen = MutableStateFlow(false)
    private val edits = MutableSharedFlow<Unit>()
    private val network = MutableSharedFlow<Unit>()

    /** Counts the requests the server would get. */
    private inner class FakeSync(private val test: TestScope) : StationSyncRepository {
        var requests = 0
        var finished = 0
        var changed = false
        var error: CloudError? = null
        var takes = 0.seconds

        override val state = MutableStateFlow<StationSyncState>(
            StationSyncState.On(syncing = false, lastSyncedAt = null, error = null)
        )
        override val stationStatuses: Flow<Map<String, StationSyncStatus>> = flowOf(emptyMap())
        override val conflicts: Flow<List<SyncConflict>> = flowOf(emptyList())
        override val reviewNow: Flow<Unit> = flowOf()
        override suspend fun resolve(choices: List<ConflictChoice>) {}
        override suspend fun sync(onlyIfChanged: Boolean): StationSyncResult {
            if (onlyIfChanged && !changed) return StationSyncResult.Synced
            requests++
            delay(takes)
            finished++
            val on = state.value as StationSyncState.On
            error?.let {
                state.value = on.copy(error = it)
                return StationSyncResult.Failed(it)
            }
            changed = false
            state.value = on.copy(error = null, lastSyncedAt = test.currentTime)
            return StationSyncResult.Synced
        }
        override suspend fun isOn() = false
        override suspend fun setEnabled(enabled: Boolean) {}
        override suspend fun fixIds() = StationSyncResult.Off
        override suspend fun disconnect() {}
    }

    private fun TestScope.started(): FakeSync {
        val sync = FakeSync(this)
        val timing = StationSyncTiming(sync, now = { currentTime }, timeSource = testScheduler.timeSource)
        backgroundScope.launch { timing.run(onScreen, edits, network) }
        runCurrent()
        return sync
    }

    private fun TestScope.pass(time: Duration) {
        advanceTimeBy(time)
        runCurrent()
    }

    private fun TestScope.show(visible: Boolean) {
        onScreen.value = visible
        runCurrent()
    }

    private suspend fun TestScope.edit(sync: FakeSync) {
        sync.changed = true
        edits.emit(Unit)
        runCurrent()
    }

    @Test
    fun `it syncs on opening and every 15 minutes on screen, and never in the background`() = runTest {
        val sync = started()
        pass(3.hours)
        assertEquals(0, sync.requests)
        show(true)
        assertEquals(1, sync.requests)
        pass(30.minutes)
        assertEquals(3, sync.requests)
        show(false)
        pass(24.hours)
        assertEquals(3, sync.requests)
    }

    @Test
    fun `reopening soon after a sync doesn't sync again`() = runTest {
        val sync = started()
        show(true)
        show(false)
        pass(1.minutes)
        show(true)
        assertEquals(1, sync.requests)
        show(false)
        pass(2.minutes)
        show(true)
        assertEquals(2, sync.requests)
    }

    @Test
    fun `edits made close together go in one request, and leaving the app sends them at once`() = runTest {
        val sync = started()
        show(true)
        repeat(3) {
            edit(sync)
            pass(5.seconds)
        }
        assertEquals(1, sync.requests)
        pass(5.seconds)
        assertEquals(2, sync.requests)

        edit(sync)
        show(false)
        assertEquals(3, sync.requests)
        pass(1.minutes)
        assertEquals(3, sync.requests)
    }

    @Test
    fun `after server errors it waits longer each time`() = runTest {
        val sync = started()
        sync.error = CloudError.Server
        show(true)
        assertEquals(1, sync.requests)
        edit(sync) // Held back too.
        pass(59.seconds)
        assertEquals(1, sync.requests)
        pass(1.seconds)
        assertEquals(2, sync.requests)
        pass(5.minutes)
        assertEquals(3, sync.requests)
        pass(14.minutes)
        assertEquals(3, sync.requests)
        sync.error = null
        pass(1.minutes)
        assertEquals(4, sync.requests)
        assertEquals(false, sync.changed)
        pass(15.minutes)
        assertEquals(5, sync.requests)
    }

    @Test
    fun `it waits as long as the server asks`() = runTest {
        val sync = started()
        sync.error = CloudError.TooManyRequests(1800)
        show(true)
        show(false)
        pass(20.minutes)
        show(true)
        assertEquals(1, sync.requests)
        pass(10.minutes)
        assertEquals(2, sync.requests)
    }

    @Test
    fun `the connection coming back retries an offline sync`() = runTest {
        val sync = started()
        sync.error = CloudError.Offline
        show(true)
        sync.error = null
        network.emit(Unit)
        runCurrent()
        assertEquals(2, sync.requests)
        network.emit(Unit)
        runCurrent()
        assertEquals(2, sync.requests)
    }

    @Test
    fun `leaving the app lets a running sync finish`() = runTest {
        val sync = started()
        sync.takes = 5.seconds
        show(true)
        show(false)
        pass(5.seconds)
        assertEquals(1, sync.requests)
        assertEquals(1, sync.finished)
    }
}
