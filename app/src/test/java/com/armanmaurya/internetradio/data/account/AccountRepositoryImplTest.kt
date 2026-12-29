package com.armanmaurya.internetradio.data.account

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.armanmaurya.internetradio.data.cloud.CloudClient
import com.armanmaurya.internetradio.data.cloud.SessionStore
import com.armanmaurya.internetradio.domain.account.model.Account
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.account.model.DeleteAccountResult
import com.armanmaurya.internetradio.domain.account.model.DeviceSignIn
import com.armanmaurya.internetradio.domain.account.model.DeviceSignInPoll
import com.armanmaurya.internetradio.domain.account.model.DeviceLinkRequest
import com.armanmaurya.internetradio.domain.account.model.LinkDeviceResult
import com.armanmaurya.internetradio.domain.account.model.LookUpDeviceResult
import com.armanmaurya.internetradio.domain.account.model.StartDeviceSignInResult
import com.armanmaurya.internetradio.domain.account.model.SendCodeResult
import com.armanmaurya.internetradio.domain.account.model.VerifyCodeResult
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.ConflictChoice
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

/** Runs the real client against a fake server. */
class AccountRepositoryImplTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var store: SessionStore
    private lateinit var repository: AccountRepositoryImpl

    @Before
    fun setUp() {
        server.start()
        store = SessionStore(
            PreferenceDataStoreFactory.create(scope = storeScope) {
                File(folder.root, "session.preferences_pb")
            }
        )
        repository = repositoryFor(server.url("/").toString())
    }

    @After
    fun tearDown() {
        storeScope.cancel()
        server.close()
    }

    private val stationSync = object : StationSyncRepository {
        var disconnects = 0
        override val state: Flow<StationSyncState> = flowOf(StationSyncState.Off)
        override val stationStatuses: Flow<Map<String, StationSyncStatus>> = flowOf(emptyMap())
        override val conflicts: Flow<List<SyncConflict>> = flowOf(emptyList())
        override val reviewNow: Flow<Unit> = flowOf()
        override suspend fun resolve(choices: List<ConflictChoice>) {}
        override suspend fun isOn() = false
        override suspend fun setEnabled(enabled: Boolean) {}
        var onSync: suspend (onlyIfChanged: Boolean) -> Unit = {}
        override suspend fun sync(onlyIfChanged: Boolean): StationSyncResult {
            onSync(onlyIfChanged)
            return StationSyncResult.Off
        }
        override suspend fun fixIds() = StationSyncResult.Off
        override suspend fun disconnect() {
            disconnects++
        }
    }

    private fun repositoryFor(url: String) =
        AccountRepositoryImpl(CloudClient(url, OkHttpClient(), store), store, stationSync)

    private fun reply(code: Int, body: String = "", vararg headers: Pair<String, String>) {
        val builder = MockResponse.Builder().code(code).body(body)
        headers.forEach { (name, value) -> builder.addHeader(name, value) }
        server.enqueue(if (code == 204) MockResponse.Builder().code(204).build() else builder.build())
    }

    private fun error(code: String) = """{"error":{"code":"$code","message":"text"}}"""

    private fun nextRequest() = server.takeRequest(5, TimeUnit.SECONDS)!!

    private val signedIn = AccountState.SignedIn(Account("u1", "me@mail.com"))

    private val tvCode = """{"device_code":"secret-1","user_code":"WDJB-MJHT","verification_uri":"http://localhost:8080/device",""" +
        """"verification_uri_complete":"http://localhost:8080/device?code=WDJBMJHT","expires_in":600,"interval":5}"""

    @Test
    fun `a TV sign-in starts with a code to show and signs in once approved`() = runBlocking {
        reply(200, tvCode)
        val started = repository.startDeviceSignIn() as StartDeviceSignInResult.Started
        assertEquals(
            DeviceSignIn("secret-1", "WDJB-MJHT", "http://localhost:8080/device", "http://localhost:8080/device?code=WDJBMJHT", 600, 5),
            started.signIn
        )
        val start = nextRequest()
        assertEquals("/v1/auth/device", start.url.encodedPath)
        assertEquals("""{"device_name":""}""", start.body!!.utf8())

        reply(400, error("authorization_pending"))
        assertEquals(DeviceSignInPoll.Pending, repository.pollDeviceSignIn(started.signIn))
        val poll = nextRequest()
        assertEquals("/v1/auth/device/token", poll.url.encodedPath)
        assertEquals("""{"device_code":"secret-1"}""", poll.body!!.utf8())
        assertEquals(AccountState.SignedOut, repository.state.first())

        reply(200, """{"token":"t1","user":{"id":"u1","email":"me@mail.com"}}""")
        assertEquals(DeviceSignInPoll.SignedIn, repository.pollDeviceSignIn(started.signIn))
        assertEquals(signedIn, repository.state.first())
    }

    @Test
    fun `each answer while waiting for approval is understood`() = runBlocking {
        val signIn = DeviceSignIn("secret-1", "WDJB-MJHT", "u", "u", 600, 5)
        for ((code, expected) in listOf(
            "slow_down" to DeviceSignInPoll.SlowDown,
            "expired_token" to DeviceSignInPoll.Expired,
            "access_denied" to DeviceSignInPoll.Denied,
            "something_new" to DeviceSignInPoll.Failed(CloudError.Server)
        )) {
            reply(400, error(code))
            assertEquals(expected, repository.pollDeviceSignIn(signIn))
        }
    }

    @Test
    fun `a code answer missing what the TV needs is a server problem`() = runBlocking {
        reply(200, """{"device_code":"secret-1","expires_in":600}""")
        assertEquals(StartDeviceSignInResult.Failed(CloudError.Server), repository.startDeviceSignIn())
    }

    @Test
    fun `signing in saves the account`() = runBlocking {
        reply(202)
        assertEquals(SendCodeResult.Sent, repository.sendCode("me@mail.com"))
        val send = nextRequest()
        assertEquals("/v1/auth/code", send.url.encodedPath)
        assertNull(send.headers["Authorization"])

        reply(200, """{"token":"t1","user":{"id":"u1","email":"me@mail.com","created_at":"2026-01-01T00:00:00Z"}}""")
        assertEquals(VerifyCodeResult.SignedIn, repository.verifyCode("me@mail.com", "012345"))
        assertEquals("""{"email":"me@mail.com","code":"012345","device_name":""}""", nextRequest().body!!.utf8())
        assertEquals(signedIn, repository.state.first())
    }

    @Test
    fun `refusals are told apart`() = runBlocking {
        reply(400, error("invalid_email"))
        assertEquals(SendCodeResult.InvalidEmail, repository.sendCode("x"))
        reply(401, error("invalid_code"))
        assertEquals(VerifyCodeResult.WrongCode, repository.verifyCode("me@mail.com", "000000"))
        reply(429, error("rate_limited"), "Retry-After" to "42")
        assertEquals(
            SendCodeResult.Failed(CloudError.TooManyRequests(42)), repository.sendCode("me@mail.com")
        )
        assertEquals(AccountState.SignedOut, repository.state.first())
    }

    @Test
    fun `a broken server is not mistaken for a sign-in`() = runBlocking {
        reply(500, error("internal"))
        assertEquals(SendCodeResult.Failed(CloudError.Server), repository.sendCode("me@mail.com"))
        listOf("{}", "<html>", """{"token":"t1"}""").forEach {
            reply(200, it)
            assertEquals(it, VerifyCodeResult.Failed(CloudError.Server), repository.verifyCode("me@mail.com", "123456"))
        }
        reply(502, "<html>")
        assertEquals(SendCodeResult.Failed(CloudError.Server), repository.sendCode("me@mail.com"))
        assertEquals(AccountState.SignedOut, repository.state.first())
    }

    @Test
    fun `signing out clears the login, stops sync for good and tells the server`() = runBlocking {
        store.save("u1", "me@mail.com", "t1")
        reply(204)
        repository.signOut()
        assertEquals(AccountState.SignedOut, repository.state.first())
        assertEquals(1, stationSync.disconnects)
        val request = nextRequest()
        assertEquals("/v1/auth/logout", request.url.encodedPath)
        assertEquals("Bearer t1", request.headers["Authorization"])
    }

    @Test
    fun `signing out sends the last changes while the login is still there, and never fetches without any`() = runBlocking {
        store.save("u1", "me@mail.com", "t1")
        reply(204)
        val syncs = mutableListOf<String>()
        stationSync.onSync = { onlyIfChanged ->
            syncs += "only if changed: $onlyIfChanged, token: ${store.session.first()?.token}, disconnects: ${stationSync.disconnects}"
        }
        repository.signOut()
        assertEquals(listOf("only if changed: true, token: t1, disconnects: 0"), syncs)
        assertEquals(1, stationSync.disconnects)
    }

    @Test
    fun `signing out doesn't wait for a server that never answers`() = runTest {
        store.save("u1", "me@mail.com", "t1")
        reply(204)
        stationSync.onSync = { awaitCancellation() }
        repository.signOut()
        assertEquals(AccountState.SignedOut, repository.state.first())
        assertTrue("$currentTime ms", currentTime in 1..10_000)
    }

    @Test
    fun `without a connection, signing out works but deleting the account does not`() = runBlocking {
        store.save("u1", "me@mail.com", "t1")
        server.close()
        assertEquals(DeleteAccountResult.Failed(CloudError.Offline), repository.deleteAccount())
        assertEquals(signedIn, repository.state.first())
        assertEquals(0, stationSync.disconnects)
        repository.signOut()
        assertEquals(AccountState.SignedOut, repository.state.first())
    }

    @Test
    fun `deleting the account signs out`() = runBlocking {
        store.save("u1", "me@mail.com", "t1")
        reply(204)
        assertEquals(DeleteAccountResult.Deleted, repository.deleteAccount())
        assertEquals(1, stationSync.disconnects)
        val request = nextRequest()
        assertEquals("DELETE", request.method)
        assertEquals("Bearer t1", request.headers["Authorization"])
        assertEquals(AccountState.SignedOut, repository.state.first())
    }

    @Test
    fun `an expired login keeps the account but not the token`() = runBlocking {
        store.save("u1", "me@mail.com", "t1")
        reply(401, error("unauthenticated"))
        assertEquals(DeleteAccountResult.Failed(CloudError.LoginExpired), repository.deleteAccount())
        assertEquals(AccountState.LoginExpired(signedIn.account), repository.state.first())
        assertNull(store.session.first()!!.token)
    }

    @Test
    fun `an old token's expiry leaves a newer login alone`() = runBlocking {
        store.save("u1", "me@mail.com", "new")
        store.expire("old")
        assertEquals(signedIn, repository.state.first())
    }

    @Test
    fun `the token is not printed, and no address means no sign-in`() = runBlocking {
        store.save("u1", "me@mail.com", "secret-token")
        assertFalse(store.session.first().toString().contains("secret-token"))
        assertFalse(repositoryFor("").isAvailable)
    }

    @Test
    fun `linking a TV looks its code up, then approves or denies it, signed in`() = runBlocking {
        store.save("u1", "me@mail.com", "t1")
        reply(200, """{"device_name":"Living room TV","user_code":"WDJB-MJHT","expires_at":"2026-12-25T10:15:00+05:30"}""")
        assertEquals(
            LookUpDeviceResult.Found(DeviceLinkRequest("Living room TV", "WDJBMJHT", 1_798_173_900_000L)),
            repository.lookUpDevice("wdjb mjht")
        )
        val lookup = nextRequest()
        assertEquals("/v1/auth/device/WDJBMJHT", lookup.url.encodedPath)
        assertEquals("Bearer t1", lookup.headers["Authorization"])

        reply(204)
        assertEquals(LinkDeviceResult.Done, repository.linkDevice("WDJB-MJHT", approve = true))
        val approve = nextRequest()
        assertEquals("/v1/auth/device/approve", approve.url.encodedPath)
        assertEquals("""{"user_code":"WDJBMJHT","approve":true}""", approve.body!!.utf8())

        reply(204)
        assertEquals(LinkDeviceResult.Done, repository.linkDevice("WDJBMJHT", approve = false))
        assertEquals("""{"user_code":"WDJBMJHT","approve":false}""", nextRequest().body!!.utf8())
    }

    @Test
    fun `a TV code that is wrong, used or expired is told apart from other problems`() = runBlocking {
        store.save("u1", "me@mail.com", "t1")
        reply(404, error("invalid_user_code"))
        assertEquals(LookUpDeviceResult.InvalidCode, repository.lookUpDevice("WDJBMJHT"))
        reply(404, error("invalid_user_code"))
        assertEquals(LinkDeviceResult.InvalidCode, repository.linkDevice("WDJBMJHT", approve = true))
        reply(429, error("rate_limited"), "Retry-After" to "60")
        assertEquals(LookUpDeviceResult.Failed(CloudError.TooManyRequests(60)), repository.lookUpDevice("WDJBMJHT"))
        reply(400, error("invalid_request"))
        assertEquals(LinkDeviceResult.Failed(CloudError.Server), repository.linkDevice("WDJBMJHT", approve = true))
    }

    @Test
    fun `a missing or odd expiry still finds the TV`() = runBlocking {
        reply(200, """{"device_name":"TV","user_code":"WDJB-MJHT","expires_at":"soon"}""")
        assertEquals(
            LookUpDeviceResult.Found(DeviceLinkRequest("TV", "WDJBMJHT", null)),
            repository.lookUpDevice("WDJBMJHT")
        )
    }
}
