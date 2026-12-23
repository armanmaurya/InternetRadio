package com.armanmaurya.internetradio.domain.account.repository

import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.account.model.DeleteAccountResult
import com.armanmaurya.internetradio.domain.account.model.SendCodeResult
import com.armanmaurya.internetradio.domain.account.model.VerifyCodeResult
import kotlinx.coroutines.flow.Flow

/** Passwordless email accounts. Signing in with an unknown email creates the account. */
interface AccountRepository {
    /** False in builds that have no server to sign in to. */
    val isAvailable: Boolean

    /** Cloud features watch this to know when they can run. */
    val state: Flow<AccountState>

    suspend fun sendCode(email: String): SendCodeResult
    suspend fun verifyCode(email: String, code: String): VerifyCodeResult

    /** Signs out on this device right away, even offline. */
    suspend fun signOut()

    /** Deletes the account and everything the server has for it, but nothing on this device. */
    suspend fun deleteAccount(): DeleteAccountResult
}
