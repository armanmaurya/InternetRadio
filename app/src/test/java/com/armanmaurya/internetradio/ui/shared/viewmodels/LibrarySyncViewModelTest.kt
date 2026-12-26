package com.armanmaurya.internetradio.ui.shared.viewmodels

import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibrarySyncViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val sync = FakeStationSyncRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `asking again while syncing does nothing, and each sync reports how it ended`() = runTest(dispatcher) {
        val viewModel = librarySyncViewModel(sync)

        viewModel.syncNow()
        viewModel.syncNow()
        advanceUntilIdle()
        assertTrue(viewModel.syncing.value)
        assertEquals(1, sync.syncs)

        val failed = StationSyncResult.Failed(CloudError.Offline)
        sync.answer.complete(failed)
        assertEquals(failed, viewModel.syncResults.first())
        assertFalse(viewModel.syncing.value)

        sync.answer = CompletableDeferred(StationSyncResult.Synced)
        viewModel.syncNow()
        assertEquals(StationSyncResult.Synced, viewModel.syncResults.first())
        assertEquals(2, sync.syncs)
    }
}
