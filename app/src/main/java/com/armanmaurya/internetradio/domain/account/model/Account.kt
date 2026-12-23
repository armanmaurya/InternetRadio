package com.armanmaurya.internetradio.domain.account.model

data class Account(val id: String, val email: String)

sealed interface AccountState {
    data object SignedOut : AccountState
    data class SignedIn(val account: Account) : AccountState

    /** The server ended the login. The user should sign in again; nothing on the device is lost. */
    data class LoginExpired(val account: Account) : AccountState
}
