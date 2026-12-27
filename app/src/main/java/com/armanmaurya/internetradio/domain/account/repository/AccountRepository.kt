package com.armanmaurya.internetradio.domain.account.repository

import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.account.model.DeleteAccountResult
import com.armanmaurya.internetradio.domain.account.model.SendCodeResult
import com.armanmaurya.internetradio.domain.account.model.VerifyCodeResult
import com.armanmaurya.internetradio.domain.account.model.DeviceSignIn
import com.armanmaurya.internetradio.domain.account.model.DeviceSignInPoll
import com.armanmaurya.internetradio.domain.account.model.LinkDeviceResult
import com.armanmaurya.internetradio.domain.account.model.LookUpDeviceResult
import com.armanmaurya.internetradio.domain.account.model.StartDeviceSignInResult
import kotlinx.coroutines.flow.Flow

/** Passwordless email accounts. Signing in with an unknown email creates the account. */
interface AccountRepository {
    /** False in builds that have no server to sign in to. */
    val isAvailable: Boolean

    /** Cloud features watch this to know when they can run. */
    val state: Flow<AccountState>

    suspend fun sendCode(email: String): SendCodeResult
    suspend fun verifyCode(email: String, code: String): VerifyCodeResult

    /** Starts signing this device in by approving it on another one, as a TV does. */
    suspend fun startDeviceSignIn(): StartDeviceSignInResult

    /** Asks whether [signIn] was approved, and signs in if it was. */
    suspend fun pollDeviceSignIn(signIn: DeviceSignIn): DeviceSignInPoll

    /** Finds the device that shows [code], so the user can check it before linking it. */
    suspend fun lookUpDevice(code: String): LookUpDeviceResult

    /** Signs the device showing [code] in to this account if [approve], or turns it away. */
    suspend fun linkDevice(code: String, approve: Boolean): LinkDeviceResult

    /** Signs out on this device, even offline. Sends the last changes first if that takes only a moment. */
    suspend fun signOut()

    /** Deletes the account and everything the server has for it, but nothing on this device. */
    suspend fun deleteAccount(): DeleteAccountResult
}
