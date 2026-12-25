package com.armanmaurya.internetradio.domain.account.usecase

import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.account.model.DeleteAccountResult
import com.armanmaurya.internetradio.domain.account.model.DeviceSignIn
import com.armanmaurya.internetradio.domain.account.model.DeviceSignInPoll
import com.armanmaurya.internetradio.domain.account.model.SendCodeResult
import com.armanmaurya.internetradio.domain.account.model.StartDeviceSignInResult
import com.armanmaurya.internetradio.domain.account.model.VerifyCodeResult
import com.armanmaurya.internetradio.domain.account.model.LinkDeviceResult
import com.armanmaurya.internetradio.domain.account.model.LookUpDeviceResult
import com.armanmaurya.internetradio.domain.account.repository.AccountRepository
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DeviceSignInUseCaseTest {

    private fun code(n: Int, expiresIn: Int = 600, interval: Int = 5) =
        DeviceSignIn("secret-$n", "CODE-000$n", "u", "u?code=$n", expiresIn, interval)

    private fun started(n: Int, expiresIn: Int = 600, interval: Int = 5) =
        StartDeviceSignInResult.Started(code(n, expiresIn, interval))

    /** Answers from a script, and records when each poll happened, in virtual seconds. */
    private class ScriptedAccounts(
        private val scope: TestScope,
        private val starts: MutableList<StartDeviceSignInResult>,
        private val polls: MutableList<DeviceSignInPoll>
    ) : AccountRepository {
        val pollTimes = mutableListOf<Long>()
        val polledCodes = mutableListOf<String>()
        override val isAvailable = true
        override val state: Flow<AccountState> = flowOf(AccountState.SignedOut)
        override suspend fun sendCode(email: String) = SendCodeResult.Sent
        override suspend fun verifyCode(email: String, code: String) = VerifyCodeResult.WrongCode
        override suspend fun startDeviceSignIn() = starts.removeAt(0)
        override suspend fun pollDeviceSignIn(signIn: DeviceSignIn): DeviceSignInPoll {
            pollTimes += scope.currentTime / 1000
            polledCodes += signIn.userCode
            return polls.removeAt(0)
        }
        override suspend fun lookUpDevice(code: String): LookUpDeviceResult = LookUpDeviceResult.InvalidCode
        override suspend fun linkDevice(code: String, approve: Boolean): LinkDeviceResult = LinkDeviceResult.InvalidCode
        override suspend fun signOut() {}
        override suspend fun deleteAccount() = DeleteAccountResult.Deleted
    }

    private suspend fun TestScope.signIn(
        starts: List<StartDeviceSignInResult>,
        polls: List<DeviceSignInPoll>
    ): Pair<List<DeviceSignInState>, ScriptedAccounts> {
        val accounts = ScriptedAccounts(this, starts.toMutableList(), polls.toMutableList())
        val useCase = DeviceSignInUseCase(accounts).also { it.now = { currentTime } }
        return useCase().toList() to accounts
    }

    @Test
    fun `it shows the code, asks every interval, and stops once signed in`() = runTest {
        val (states, accounts) = signIn(
            listOf(started(1)),
            listOf(DeviceSignInPoll.Pending, DeviceSignInPoll.Pending, DeviceSignInPoll.SignedIn)
        )
        assertEquals(DeviceSignInState.Starting, states.first())
        assertEquals(DeviceSignInState.Waiting(code(1)), states[1])
        assertEquals(DeviceSignInState.SignedIn, states.last())
        assertEquals(listOf(5L, 10L, 15L), accounts.pollTimes)
    }

    @Test
    fun `being told to slow down waits 5 seconds longer from then on`() = runTest {
        val (_, accounts) = signIn(
            listOf(started(1)),
            listOf(DeviceSignInPoll.SlowDown, DeviceSignInPoll.Pending, DeviceSignInPoll.SignedIn)
        )
        assertEquals(listOf(5L, 15L, 25L), accounts.pollTimes)
    }

    @Test
    fun `an expired code is replaced by a new one`() = runTest {
        val (states, accounts) = signIn(
            listOf(started(1), started(2)),
            listOf(DeviceSignInPoll.Expired, DeviceSignInPoll.SignedIn)
        )
        assertEquals(listOf("CODE-0001", "CODE-0002"), accounts.polledCodes)
        assertTrue(DeviceSignInState.Waiting(code(2)) in states)
        assertEquals(DeviceSignInState.SignedIn, states.last())
    }

    @Test
    fun `offline, the code is replaced once its time is up, never asked about after`() = runTest {
        val (states, accounts) = signIn(
            listOf(started(1, expiresIn = 12), started(2)),
            listOf(
                DeviceSignInPoll.Failed(CloudError.Offline),
                DeviceSignInPoll.Failed(CloudError.Offline),
                DeviceSignInPoll.SignedIn
            )
        )
        // Code 1 is asked about at 5 and 10 s; at 15 s it has expired, so code 2 is fetched.
        assertEquals(listOf("CODE-0001", "CODE-0001", "CODE-0002"), accounts.polledCodes)
        assertEquals(listOf(5L, 10L, 20L), accounts.pollTimes)
        assertTrue(DeviceSignInState.Waiting(code(1, expiresIn = 12), CloudError.Offline) in states)
    }

    @Test
    fun `a connection problem shows, then clears once the server answers`() = runTest {
        val (states, _) = signIn(
            listOf(started(1)),
            listOf(DeviceSignInPoll.Failed(CloudError.Offline), DeviceSignInPoll.Pending, DeviceSignInPoll.SignedIn)
        )
        assertEquals(
            listOf(
                DeviceSignInState.Starting,
                DeviceSignInState.Waiting(code(1)),
                DeviceSignInState.Waiting(code(1), CloudError.Offline),
                DeviceSignInState.Waiting(code(1)),
                DeviceSignInState.SignedIn
            ),
            states
        )
    }

    @Test
    fun `asked to wait by the server, it waits at least that long`() = runTest {
        val (_, accounts) = signIn(
            listOf(started(1)),
            listOf(DeviceSignInPoll.Failed(CloudError.TooManyRequests(30)), DeviceSignInPoll.SignedIn)
        )
        assertEquals(listOf(5L, 35L), accounts.pollTimes)
    }

    @Test
    fun `a denied sign-in ends and waits for the user`() = runTest {
        val (states, _) = signIn(listOf(started(1)), listOf(DeviceSignInPoll.Denied))
        assertEquals(DeviceSignInState.Denied, states.last())
    }

    @Test
    fun `no code means a failure the user can retry`() = runTest {
        val (states, _) = signIn(listOf(StartDeviceSignInResult.Failed(CloudError.Offline)), emptyList())
        assertEquals(listOf(DeviceSignInState.Starting, DeviceSignInState.Failed(CloudError.Offline)), states)
    }
}
