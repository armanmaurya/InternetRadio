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
import com.armanmaurya.internetradio.domain.account.repository.AccountRepository
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AccountRepositoryImpl @Inject constructor(
    private val cloudClient: CloudClient,
    private val sessionStore: SessionStore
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
        val request = VerifyCodeRequest(email, code, deviceName = Build.MODEL.orEmpty())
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

    // Finishes even if the screen that asked is closed
    override suspend fun signOut() = withContext(NonCancellable) {
        val token = sessionStore.session.first()?.token
        sessionStore.clear()
        // Best effort: offline, the login stays on the server until it expires unused
        if (token != null) scope.launch { cloudClient.send { api.signOut(CloudClient.bearer(token)) } }
        Unit
    }

    override suspend fun deleteAccount(): DeleteAccountResult =
        when (val result = cloudClient.send { api.deleteAccount() }) {
            is CloudResult.Success -> {
                sessionStore.clear()
                DeleteAccountResult.Deleted
            }
            is CloudResult.Rejected -> DeleteAccountResult.Failed(CloudError.Server)
            is CloudResult.Failed -> DeleteAccountResult.Failed(result.error)
        }
}
