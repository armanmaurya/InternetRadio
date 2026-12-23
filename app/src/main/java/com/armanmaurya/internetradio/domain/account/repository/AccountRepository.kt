package com.armanmaurya.internetradio.domain.account.repository

import kotlinx.coroutines.flow.StateFlow

/** Passwordless email accounts. Signing in with an unknown email creates the account. */
interface AccountRepository {
    /** Email of the signed-in user, or null when signed out. */
    val signedInEmail: StateFlow<String?>

    suspend fun sendCode(email: String)

    /** Signs in and returns true if [code] is correct for [email]. */
    suspend fun verifyCode(email: String, code: String): Boolean

    fun signOut()
}
