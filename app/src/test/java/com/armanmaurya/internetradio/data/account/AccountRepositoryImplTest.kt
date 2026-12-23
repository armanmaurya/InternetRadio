package com.armanmaurya.internetradio.data.account

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.armanmaurya.internetradio.data.cloud.CloudClient
import com.armanmaurya.internetradio.data.cloud.SessionStore
import com.armanmaurya.internetradio.domain.account.model.Account
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.account.model.DeleteAccountResult
import com.armanmaurya.internetradio.domain.account.model.SendCodeResult
import com.armanmaurya.internetradio.domain.account.model.VerifyCodeResult
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    private fun repositoryFor(url: String) =
        AccountRepositoryImpl(CloudClient(url, OkHttpClient(), store), store)

    private fun reply(code: Int, body: String = "", vararg headers: Pair<String, String>) {
        val builder = MockResponse.Builder().code(code).body(body)
        headers.forEach { (name, value) -> builder.addHeader(name, value) }
        server.enqueue(if (code == 204) MockResponse.Builder().code(204).build() else builder.build())
    }

    private fun error(code: String) = """{"error":{"code":"$code","message":"text"}}"""

    private fun nextRequest() = server.takeRequest(5, TimeUnit.SECONDS)!!

    private val signedIn = AccountState.SignedIn(Account("u1", "me@mail.com"))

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
    fun `signing out clears the login and tells the server`() = runBlocking {
        store.save("u1", "me@mail.com", "t1")
        reply(204)
        repository.signOut()
        assertEquals(AccountState.SignedOut, repository.state.first())
        val request = nextRequest()
        assertEquals("/v1/auth/logout", request.url.encodedPath)
        assertEquals("Bearer t1", request.headers["Authorization"])
    }

    @Test
    fun `without a connection, signing out works but deleting the account does not`() = runBlocking {
        store.save("u1", "me@mail.com", "t1")
        server.close()
        assertEquals(DeleteAccountResult.Failed(CloudError.Offline), repository.deleteAccount())
        assertEquals(signedIn, repository.state.first())
        repository.signOut()
        assertEquals(AccountState.SignedOut, repository.state.first())
    }

    @Test
    fun `deleting the account signs out`() = runBlocking {
        store.save("u1", "me@mail.com", "t1")
        reply(204)
        assertEquals(DeleteAccountResult.Deleted, repository.deleteAccount())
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
}
