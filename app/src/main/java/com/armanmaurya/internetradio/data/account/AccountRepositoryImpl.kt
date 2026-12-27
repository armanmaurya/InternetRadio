package com.armanmaurya.internetradio.data.account

import android.os.Build
import com.armanmaurya.internetradio.data.cloud.CloudClient
import com.armanmaurya.internetradio.data.cloud.CloudResult
import com.armanmaurya.internetradio.data.cloud.SessionStore
import com.armanmaurya.internetradio.domain.account.model.Account
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.account.model.DeleteAccountResult
import com.armanmaurya.internetradio.domain.account.model.SendCodeResult
import com.armanmaurya.internetradio.domain.account.model.VerifyCodeResult
import com.armanmaurya.internetradio.domain.account.model.DeviceSignIn
import com.armanmaurya.internetradio.domain.account.model.DeviceSignInPoll
import com.armanmaurya.internetradio.domain.account.model.DeviceLinkRequest
import com.armanmaurya.internetradio.domain.account.model.LinkCode
import com.armanmaurya.internetradio.domain.account.model.LinkDeviceResult
import com.armanmaurya.internetradio.domain.account.model.LookUpDeviceResult
import com.armanmaurya.internetradio.domain.account.model.StartDeviceSignInResult
import com.armanmaurya.internetradio.domain.account.repository.AccountRepository
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

@Singleton
class AccountRepositoryImpl @Inject constructor(
    private val cloudClient: CloudClient,
    private val sessionStore: SessionStore,
    private val stationSync: StationSyncRepository
) : AccountRepository {

    private val api = cloudClient.create<AccountApi>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val isAvailable: Boolean get() = cloudClient.isAvailable

    override val state: Flow<AccountState> = sessionStore.session.map { session ->
        when {
            session == null -> AccountState.SignedOut
            session.token == null -> AccountState.LoginExpired(Account(session.accountId, session.email))
            else -> AccountState.SignedIn(Account(session.accountId, session.email))
        }
    }

    override suspend fun sendCode(email: String): SendCodeResult =
        when (val result = cloudClient.send { api.sendCode(SendCodeRequest(email)) }) {
            is CloudResult.Success -> SendCodeResult.Sent
            is CloudResult.Rejected ->
                if (result.code == "invalid_email") SendCodeResult.InvalidEmail
                else SendCodeResult.Failed(CloudError.Server)
            is CloudResult.Failed -> SendCodeResult.Failed(result.error)
        }

    override suspend fun verifyCode(email: String, code: String): VerifyCodeResult {
        val request = VerifyCodeRequest(email, code, deviceName = deviceName())
        return when (val result = cloudClient.call { api.verifyCode(request) }) {
            is CloudResult.Success -> {
                val token = result.value.token
                val id = result.value.user?.id
                if (token.isNullOrBlank() || id.isNullOrBlank()) {
                    VerifyCodeResult.Failed(CloudError.Server)
                } else {
                    sessionStore.save(id, result.value.user.email ?: email, token)
                    VerifyCodeResult.SignedIn
                }
            }
            is CloudResult.Rejected ->
                if (result.code == "invalid_code") VerifyCodeResult.WrongCode
                else VerifyCodeResult.Failed(CloudError.Server)
            is CloudResult.Failed -> VerifyCodeResult.Failed(result.error)
        }
    }

    override suspend fun startDeviceSignIn(): StartDeviceSignInResult =
        when (val result = cloudClient.call { api.startDeviceSignIn(DeviceSignInRequest(deviceName())) }) {
            is CloudResult.Success -> {
                val body = result.value
                val signIn = DeviceSignIn(
                    deviceCode = body.deviceCode.orEmpty(),
                    userCode = body.userCode.orEmpty(),
                    verificationUri = body.verificationUri.orEmpty(),
                    verificationUriComplete = body.verificationUriComplete ?: body.verificationUri.orEmpty(),
                    expiresInSeconds = body.expiresIn ?: 0,
                    intervalSeconds = (body.interval ?: DEFAULT_INTERVAL_SECONDS).coerceAtLeast(1)
                )
                if (signIn.deviceCode.isBlank() || signIn.userCode.isBlank() ||
                    signIn.verificationUri.isBlank() || signIn.expiresInSeconds <= 0
                ) StartDeviceSignInResult.Failed(CloudError.Server)
                else StartDeviceSignInResult.Started(signIn)
            }
            is CloudResult.Rejected -> StartDeviceSignInResult.Failed(CloudError.Server)
            is CloudResult.Failed -> StartDeviceSignInResult.Failed(result.error)
        }

    override suspend fun pollDeviceSignIn(signIn: DeviceSignIn): DeviceSignInPoll =
        when (val result = cloudClient.call { api.pollDeviceSignIn(DeviceTokenRequest(signIn.deviceCode)) }) {
            is CloudResult.Success -> {
                val token = result.value.token
                val user = result.value.user
                if (token.isNullOrBlank() || user?.id.isNullOrBlank() || user?.email.isNullOrBlank()) {
                    DeviceSignInPoll.Failed(CloudError.Server)
                } else {
                    sessionStore.save(user!!.id!!, user.email!!, token)
                    DeviceSignInPoll.SignedIn
                }
            }
            is CloudResult.Rejected -> when (result.code) {
                "authorization_pending" -> DeviceSignInPoll.Pending
                "slow_down" -> DeviceSignInPoll.SlowDown
                "expired_token" -> DeviceSignInPoll.Expired
                "access_denied" -> DeviceSignInPoll.Denied
                else -> DeviceSignInPoll.Failed(CloudError.Server)
            }
            is CloudResult.Failed -> DeviceSignInPoll.Failed(result.error)
        }

    override suspend fun lookUpDevice(code: String): LookUpDeviceResult =
        when (val result = cloudClient.call { api.lookUpDevice(LinkCode.normalize(code)) }) {
            is CloudResult.Success -> LookUpDeviceResult.Found(
                DeviceLinkRequest(
                    deviceName = result.value.deviceName.orEmpty(),
                    code = LinkCode.normalize(result.value.userCode ?: code),
                    expiresAt = result.value.expiresAt?.let(::parseInstant)
                )
            )
            is CloudResult.Rejected ->
                if (result.code == INVALID_USER_CODE) LookUpDeviceResult.InvalidCode
                else LookUpDeviceResult.Failed(CloudError.Server)
            is CloudResult.Failed -> LookUpDeviceResult.Failed(result.error)
        }

    override suspend fun linkDevice(code: String, approve: Boolean): LinkDeviceResult {
        val request = ApproveDeviceRequest(LinkCode.normalize(code), approve)
        return when (val result = cloudClient.send { api.approveDevice(request) }) {
            is CloudResult.Success -> LinkDeviceResult.Done
            is CloudResult.Rejected ->
                if (result.code == INVALID_USER_CODE) LinkDeviceResult.InvalidCode
                else LinkDeviceResult.Failed(CloudError.Server)
            is CloudResult.Failed -> LinkDeviceResult.Failed(result.error)
        }
    }

    private fun parseInstant(text: String): Long? = try {
        OffsetDateTime.parse(text).toInstant().toEpochMilli()
    } catch (_: DateTimeParseException) {
        null
    }

    // Finishes even if the screen that asked is closed
    override suspend fun signOut() = withContext(NonCancellable) {
        // Changes made just before haven't been sent yet, and would be forgotten below.
        withTimeoutOrNull(LAST_SYNC_LIMIT) { stationSync.sync(onlyIfChanged = true) }
        val token = sessionStore.session.first()?.token
        // Clearing the login first stops new syncs; then the phone forgets the account entirely.
        sessionStore.clear()
        stationSync.disconnect()
        // Best effort: offline, the login stays on the server until it expires unused
        if (token != null) scope.launch { cloudClient.send { api.signOut(CloudClient.bearer(token)) } }
        Unit
    }

    override suspend fun deleteAccount(): DeleteAccountResult =
        when (val result = cloudClient.send { api.deleteAccount() }) {
            is CloudResult.Success -> {
                sessionStore.clear()
                stationSync.disconnect()
                DeleteAccountResult.Deleted
            }
            is CloudResult.Rejected -> DeleteAccountResult.Failed(CloudError.Server)
            is CloudResult.Failed -> DeleteAccountResult.Failed(result.error)
        }

    private fun deviceName() = Build.MODEL.orEmpty()

    private companion object {
        /** The server's default, in case an answer leaves it out. */
        const val DEFAULT_INTERVAL_SECONDS = 5
        const val INVALID_USER_CODE = "invalid_user_code"

        /** Signing out has to work with a bad connection too. */
        val LAST_SYNC_LIMIT = 5.seconds
    }
}
