package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.SavedStateHandle
import com.armanmaurya.internetradio.domain.account.model.Account
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.account.model.DeleteAccountResult
import com.armanmaurya.internetradio.domain.account.model.SendCodeResult
import com.armanmaurya.internetradio.domain.account.model.VerifyCodeResult
import com.armanmaurya.internetradio.domain.account.model.DeviceSignIn
import com.armanmaurya.internetradio.domain.account.model.DeviceSignInPoll
import com.armanmaurya.internetradio.domain.account.model.StartDeviceSignInResult
import com.armanmaurya.internetradio.domain.account.model.LinkDeviceResult
import com.armanmaurya.internetradio.domain.account.model.LookUpDeviceResult
import com.armanmaurya.internetradio.domain.account.repository.AccountRepository
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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

    private val repository = FakeAccountRepository()
    private lateinit var viewModel: AccountViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        viewModel = AccountViewModel(repository, SavedStateHandle())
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
    fun `sending opens the code step and blocks resend for 60 seconds`() = runTest {
        viewModel.setEmail("me@mail.com")
        viewModel.sendCode()
        assertTrue(viewModel.uiState.value.isSending)
        viewModel.codeSent.first()

        assertFalse(viewModel.uiState.value.isSending)
        assertFalse(viewModel.uiState.value.canResend)
        advanceTimeBy(59_000)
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
        assertEquals(AccountState.SignedIn(Account("u1", "me@mail.com")), viewModel.accountState.value)

        viewModel.signOut()
        advanceUntilIdle()
        assertEquals(AccountState.SignedOut, viewModel.accountState.value)
    }

    @Test
    fun `a wrong code shows an error until typing resumes`() = runTest {
        viewModel.setEmail("me@mail.com")
        viewModel.setCode("000000")
        advanceUntilIdle()
        assertEquals(AccountState.SignedOut, viewModel.accountState.value)
        assertEquals(SignInError.WrongCode, viewModel.uiState.value.error)
        assertEquals("", viewModel.uiState.value.code)

        viewModel.setCode("1")
        assertNull(viewModel.uiState.value.error)
    }

    @Test
    fun `a code typed while offline is kept for another try`() = runTest {
        repository.verifyResult = VerifyCodeResult.Failed(CloudError.Offline)
        viewModel.setEmail("me@mail.com")
        viewModel.setCode("123456")
        advanceUntilIdle()
        assertEquals(SignInError.Cloud(CloudError.Offline), viewModel.uiState.value.error)
        assertEquals("123456", viewModel.uiState.value.code)

        repository.verifyResult = null
        viewModel.verifyCode()
        advanceUntilIdle()
        assertTrue(viewModel.accountState.value is AccountState.SignedIn)
    }

    @Test
    fun `a failed send stays on the email step, and waits as long as the server says`() = runTest {
        repository.sendResult = SendCodeResult.Failed(CloudError.TooManyRequests(300))
        viewModel.setEmail("me@mail.com")
        viewModel.sendCode()
        advanceTimeBy(1_000)
        assertEquals(SignInError.Cloud(CloudError.TooManyRequests(300)), viewModel.uiState.value.error)
        assertTrue(viewModel.uiState.value.resendSeconds > 290)
        assertFalse(viewModel.uiState.value.canResend)
    }

    @Test
    fun `going back and continuing with the same email reuses the code already sent`() = runTest {
        viewModel.setEmail("me@mail.com")
        viewModel.sendCode()
        viewModel.codeSent.first()
        viewModel.sendCode()
        viewModel.codeSent.first()
        assertEquals(listOf("me@mail.com"), repository.sentTo)

        viewModel.setEmail("you@mail.com")
        viewModel.sendCode()
        viewModel.codeSent.first()
        assertEquals(listOf("me@mail.com", "you@mail.com"), repository.sentTo)
    }

    @Test
    fun `an expired login fills in its email`() = runTest {
        repository.state.value = AccountState.LoginExpired(Account("u1", "me@mail.com"))
        viewModel = AccountViewModel(repository, SavedStateHandle())
        advanceUntilIdle()
        assertEquals("me@mail.com", viewModel.uiState.value.email)
    }

    @Test
    fun `a failed deletion is reported and keeps the user signed in`() = runTest {
        repository.state.value = AccountState.SignedIn(Account("u1", "me@mail.com"))
        repository.deleteResult = DeleteAccountResult.Failed(CloudError.Offline)
        viewModel.deleteAccount()
        assertTrue(viewModel.deleteState.value.isDeleting)
        advanceUntilIdle()
        assertEquals(DeleteAccountUiState(error = CloudError.Offline), viewModel.deleteState.value)
        assertTrue(viewModel.accountState.value is AccountState.SignedIn)
    }

    @Test
    fun `an expired login leaves no error behind for after the next sign-in`() = runTest {
        repository.deleteResult = DeleteAccountResult.Failed(CloudError.LoginExpired)
        viewModel.deleteAccount()
        advanceUntilIdle()
        assertEquals(DeleteAccountUiState(), viewModel.deleteState.value)
    }
}

private class FakeAccountRepository : AccountRepository {
    override val isAvailable = true
    override val state = MutableStateFlow<AccountState>(AccountState.SignedOut)

    val sentTo = mutableListOf<String>()
    var sendResult: SendCodeResult = SendCodeResult.Sent
    /** Null accepts every code but 000000. */
    var verifyResult: VerifyCodeResult? = null
    var deleteResult: DeleteAccountResult = DeleteAccountResult.Deleted

    override suspend fun sendCode(email: String): SendCodeResult {
        delay(100)
        sentTo += email
        return sendResult
    }

    override suspend fun verifyCode(email: String, code: String): VerifyCodeResult {
        delay(100)
        verifyResult?.let { return it }
        if (code == "000000") return VerifyCodeResult.WrongCode
        state.value = AccountState.SignedIn(Account("u1", email))
        return VerifyCodeResult.SignedIn
    }

    override suspend fun startDeviceSignIn(): StartDeviceSignInResult = StartDeviceSignInResult.Failed(CloudError.Server)
    override suspend fun pollDeviceSignIn(signIn: DeviceSignIn): DeviceSignInPoll = DeviceSignInPoll.Expired

    override suspend fun lookUpDevice(code: String): LookUpDeviceResult = LookUpDeviceResult.InvalidCode
    override suspend fun linkDevice(code: String, approve: Boolean): LinkDeviceResult = LinkDeviceResult.InvalidCode
    override suspend fun signOut() {
        state.value = AccountState.SignedOut
    }

    override suspend fun deleteAccount(): DeleteAccountResult {
        delay(100)
        if (deleteResult == DeleteAccountResult.Deleted) state.value = AccountState.SignedOut
        return deleteResult
    }
}
