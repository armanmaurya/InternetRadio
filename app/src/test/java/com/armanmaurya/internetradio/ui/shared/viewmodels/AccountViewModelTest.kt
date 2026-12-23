package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.SavedStateHandle
import com.armanmaurya.internetradio.data.repository.MockAccountRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelTest {

    private lateinit var viewModel: AccountViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        viewModel = AccountViewModel(MockAccountRepository(), SavedStateHandle())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `only plausible emails can be sent a code`() {
        listOf("", "me", "me@", "me@mail", "me@mail.", "a b@mail.com").forEach {
            viewModel.setEmail(it)
            assertFalse(it, viewModel.uiState.value.canSend)
        }
        listOf("me@mail.com", " me@mail.co.uk ").forEach {
            viewModel.setEmail(it)
            assertTrue(it, viewModel.uiState.value.canSend)
        }
    }

    @Test
    fun `sending opens the code step and blocks resend for 30 seconds`() = runTest {
        viewModel.setEmail("me@mail.com")
        viewModel.sendCode()
        assertTrue(viewModel.uiState.value.isSending)
        viewModel.codeSent.first()

        assertFalse(viewModel.uiState.value.isSending)
        assertFalse(viewModel.uiState.value.canResend)
        advanceTimeBy(29_000)
        runCurrent()
        assertFalse(viewModel.uiState.value.canResend)
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(viewModel.uiState.value.canResend)
    }

    @Test
    fun `a pasted full code signs in with the trimmed email, then signs out`() = runTest {
        viewModel.setEmail(" me@mail.com ")
        viewModel.setCode("Code: 482 913")
        assertEquals("482913", viewModel.uiState.value.code)
        advanceUntilIdle()
        assertEquals("me@mail.com", viewModel.signedInEmail.value)

        viewModel.signOut()
        assertNull(viewModel.signedInEmail.value)
    }

    @Test
    fun `a wrong code shows an error until typing resumes`() = runTest {
        viewModel.setEmail("me@mail.com")
        viewModel.setCode("000000")
        advanceUntilIdle()
        assertNull(viewModel.signedInEmail.value)
        assertTrue(viewModel.uiState.value.isCodeWrong)
        assertEquals("", viewModel.uiState.value.code)

        viewModel.setCode("1")
        assertFalse(viewModel.uiState.value.isCodeWrong)
    }
}
