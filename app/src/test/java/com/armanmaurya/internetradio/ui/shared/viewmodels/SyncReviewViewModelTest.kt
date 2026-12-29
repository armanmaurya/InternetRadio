package com.armanmaurya.internetradio.ui.shared.viewmodels

import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.sync.model.SyncStation
import com.armanmaurya.internetradio.domain.sync.model.SyncStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncReviewViewModelTest {

    private val sync = FakeStationSyncRepository()
    private val both = listOf(StationField.NAME, StationField.TAGS)

    private fun station(name: String) = SyncStation(name, SyncStream("http://s"), tags = listOf(name))
    private fun changed(id: String, account: String = "Account's") =
        SyncConflict.Changed(id, station("Mine"), station(account), both)
    private fun removed(id: String) = SyncConflict.Removed(id, station("Mine"), station("Before"), songs = 2)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = SyncReviewViewModel(sync).also { viewModel ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.choices.collect {} }
    }

    @Test
    fun `this device's version is chosen until the user picks another`() = runTest {
        sync.conflicts.value = listOf(changed("a"), removed("b"))
        val viewModel = viewModel()
        val choices = viewModel.choices.value!!
        assertTrue(choices.all { it.fromAccount.isEmpty() && !it.remove })
        assertEquals(ReviewSide.DEVICE, choices[0].side)

        viewModel.choose("a", ReviewSide.ACCOUNT)
        viewModel.choose("b", ReviewSide.ACCOUNT)
        assertEquals(listOf(both.toSet(), emptySet()), viewModel.choices.value!!.map { it.fromAccount })
        assertEquals(listOf(false, true), viewModel.choices.value!!.map { it.remove })
    }

    @Test
    fun `each detail can be chosen on its own`() = runTest {
        sync.conflicts.value = listOf(changed("a"))
        val viewModel = viewModel()
        viewModel.toggleDetail("a", StationField.NAME)
        assertEquals(setOf(StationField.NAME), viewModel.choices.value!!.single().fromAccount)
        assertNull("neither side as a whole", viewModel.choices.value!!.single().side)
        viewModel.toggleDetail("a", StationField.TAGS)
        assertEquals(ReviewSide.ACCOUNT, viewModel.choices.value!!.single().side)
    }

    @Test
    fun `choosing for all changed stations never removes one`() = runTest {
        sync.conflicts.value = listOf(changed("a"), changed("b"), removed("c"))
        val viewModel = viewModel()
        viewModel.chooseForAll(removed = false, ReviewSide.ACCOUNT)
        assertEquals(listOf(ReviewSide.ACCOUNT, ReviewSide.ACCOUNT, ReviewSide.DEVICE), viewModel.choices.value!!.map { it.side })
        viewModel.chooseForAll(removed = true, ReviewSide.ACCOUNT)
        assertTrue(viewModel.choices.value!!.last().remove)
    }

    @Test
    fun `a choice is forgotten when the account's version changes under it`() = runTest {
        sync.conflicts.value = listOf(changed("a"))
        val viewModel = viewModel()
        viewModel.choose("a", ReviewSide.ACCOUNT)
        sync.conflicts.value = listOf(changed("a", account = "Newer"))
        assertEquals(ReviewSide.DEVICE, viewModel.choices.value!!.single().side)
    }

    @Test
    fun `nothing is settled until the choices are applied`() = runTest {
        sync.conflicts.value = listOf(changed("a"), removed("b"))
        val viewModel = viewModel()
        viewModel.choose("a", ReviewSide.ACCOUNT)
        assertTrue(sync.choices.isEmpty())
        viewModel.apply()
        assertEquals(listOf("a" to both.toSet(), "b" to emptySet()), sync.choices.map { it.conflict.id to it.fromAccount })
        assertEquals(emptyList<Any>(), viewModel.choices.value)
    }
}
