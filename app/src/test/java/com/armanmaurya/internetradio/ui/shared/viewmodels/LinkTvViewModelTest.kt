package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.SavedStateHandle
import com.armanmaurya.internetradio.domain.account.model.Account
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.account.model.DeleteAccountResult
import com.armanmaurya.internetradio.domain.account.model.DeviceLinkRequest
import com.armanmaurya.internetradio.domain.account.model.DeviceSignIn
import com.armanmaurya.internetradio.domain.account.model.DeviceSignInPoll
import com.armanmaurya.internetradio.domain.account.model.LinkCode
import com.armanmaurya.internetradio.domain.account.model.LinkDeviceResult
import com.armanmaurya.internetradio.domain.account.model.LookUpDeviceResult
import com.armanmaurya.internetradio.domain.account.model.SendCodeResult
import com.armanmaurya.internetradio.domain.account.model.StartDeviceSignInResult
import com.armanmaurya.internetradio.domain.account.model.VerifyCodeResult
import com.armanmaurya.internetradio.domain.account.repository.AccountRepository
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
class LinkTvViewModelTest {

    private val dispatcher: TestDispatcher = StandardTestDispatcher()
    private val repository = LinkingAccounts()
    private val tv = DeviceLinkRequest("Living room TV", "WDJBMJHT", null)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(code: String? = null) =
        LinkTvViewModel(repository, SavedStateHandle(mapOf(LinkTvViewModel.ARG_CODE to code)))

    @Test
    fun `codes are cleaned up the way the server reads them`() {
        assertEquals("WDJBMJHT", LinkCode.normalize("wdjb-mjht"))
        assertEquals("WDJBMJHT", LinkCode.normalize(" WDJB MJHT "))
        // Vowels and digits are never in a code, and nothing past 8 letters is kept.
        assertEquals("WDJBMJHT", LinkCode.normalize("WDJB-MJHTA1X"))
        assertTrue(LinkCode.isComplete("WDJBMJHT"))
        assertFalse(LinkCode.isComplete("WDJBMJH"))
        assertEquals("WDJB", LinkCode.format("WDJB"))
        assertEquals("WDJB-M", LinkCode.format("WDJBM"))
        assertEquals("WDJB-MJHT", LinkCode.format("WDJBMJHT"))
    }

    @Test
    fun `a typed code is looked up once complete, and linked only after confirming`() = runTest(dispatcher) {
        repository.state.value = signedIn
        repository.lookup = LookUpDeviceResult.Found(tv)
        val viewModel = viewModel()
        viewModel.setCode("wdjb-mjh")
        advanceUntilIdle()
        assertEquals(LinkTvStep.Enter, viewModel.uiState.value.step)
        assertEquals(emptyList<String>(), repository.calls)

        viewModel.setCode("wdjb-mjht")
        advanceUntilIdle()
        assertEquals(LinkTvStep.Confirm(tv), viewModel.uiState.value.step)
        assertEquals(listOf("look up WDJBMJHT"), repository.calls)

        viewModel.link()
        advanceUntilIdle()
        assertEquals(LinkTvStep.Linked("Living room TV"), viewModel.uiState.value.step)
        assertEquals(listOf("look up WDJBMJHT", "approve WDJBMJHT"), repository.calls)
    }

    @Test
    fun `turning a TV away denies it`() = runTest(dispatcher) {
        repository.state.value = signedIn
        repository.lookup = LookUpDeviceResult.Found(tv)
        val viewModel = viewModel("WDJBMJHT")
        advanceUntilIdle()
        viewModel.deny()
        advanceUntilIdle()
        assertEquals(LinkTvStep.Denied("Living room TV"), viewModel.uiState.value.step)
        assertEquals(listOf("look up WDJBMJHT", "deny WDJBMJHT"), repository.calls)
    }

    @Test
    fun `a scanned code waits for sign-in before it is looked up`() = runTest(dispatcher) {
        repository.lookup = LookUpDeviceResult.Found(tv)
        val viewModel = viewModel("wdjbmjht")
        advanceUntilIdle()
        assertEquals("WDJBMJHT", viewModel.uiState.value.code)
        assertEquals(emptyList<String>(), repository.calls)

        repository.state.value = signedIn
        advanceUntilIdle()
        assertEquals(LinkTvStep.Confirm(tv), viewModel.uiState.value.step)
    }

    @Test
    fun `a wrong code is said so, and a code that expired while deciding starts over`() = runTest(dispatcher) {
        repository.state.value = signedIn
        repository.lookup = LookUpDeviceResult.InvalidCode
        val viewModel = viewModel("WDJBMJHT")
        advanceUntilIdle()
        assertEquals(LinkTvError.InvalidCode, viewModel.uiState.value.error)
        assertEquals(LinkTvStep.Enter, viewModel.uiState.value.step)

        // Fixing the code clears the error.
        viewModel.setCode("WDJBMJH")
        assertNull(viewModel.uiState.value.error)

        repository.lookup = LookUpDeviceResult.Found(tv)
        repository.link = LinkDeviceResult.InvalidCode
        viewModel.setCode("WDJBMJHT")
        advanceUntilIdle()
        viewModel.link()
        advanceUntilIdle()
        assertEquals(LinkTvStep.Enter, viewModel.uiState.value.step)
        assertEquals("", viewModel.uiState.value.code)
        assertEquals(LinkTvError.InvalidCode, viewModel.uiState.value.error)
    }

    @Test
    fun `a connection problem keeps the TV to try again`() = runTest(dispatcher) {
        repository.state.value = signedIn
        repository.lookup = LookUpDeviceResult.Found(tv)
        repository.link = LinkDeviceResult.Failed(CloudError.Offline)
        val viewModel = viewModel("WDJBMJHT")
        advanceUntilIdle()
        viewModel.link()
        advanceUntilIdle()
        assertEquals(LinkTvStep.Confirm(tv), viewModel.uiState.value.step)
        assertEquals(LinkTvError.Cloud(CloudError.Offline), viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isBusy)
    }

    private val signedIn = AccountState.SignedIn(Account("u1", "me@mail.com"))
}

private class LinkingAccounts : AccountRepository {
    val calls = mutableListOf<String>()
    var lookup: LookUpDeviceResult = LookUpDeviceResult.InvalidCode
    var link: LinkDeviceResult = LinkDeviceResult.Done
    override val isAvailable = true
    override val state = MutableStateFlow<AccountState>(AccountState.SignedOut)
    override suspend fun sendCode(email: String) = SendCodeResult.Sent
    override suspend fun verifyCode(email: String, code: String) = VerifyCodeResult.WrongCode
    override suspend fun startDeviceSignIn() = StartDeviceSignInResult.Failed(CloudError.Server)
    override suspend fun pollDeviceSignIn(signIn: DeviceSignIn) = DeviceSignInPoll.Expired
    override suspend fun lookUpDevice(code: String): LookUpDeviceResult {
        calls += "look up $code"
        return lookup
    }
    override suspend fun linkDevice(code: String, approve: Boolean): LinkDeviceResult {
        calls += (if (approve) "approve " else "deny ") + code
        return link
    }
    override suspend fun signOut() {}
    override suspend fun deleteAccount() = DeleteAccountResult.Deleted
}
