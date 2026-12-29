package com.armanmaurya.internetradio.ui.shared.viewmodels

import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StationSyncViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val sync = FakeStationSyncRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `syncing by hand opens the review only if one is needed`() = runTest(dispatcher) {
        val viewModel = StationSyncViewModel(sync)
        var reviews = 0
        backgroundScope.launch { viewModel.reviewNow.collect { reviews++ } }

        sync.answer.complete(StationSyncResult.Synced)
        viewModel.syncNow()
        assertEquals(0, reviews)

        sync.answer = CompletableDeferred(StationSyncResult.NeedsReview)
        viewModel.syncNow()
        assertEquals(1, reviews)
    }
}
