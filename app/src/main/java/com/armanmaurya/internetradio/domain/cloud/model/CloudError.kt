package com.armanmaurya.internetradio.domain.cloud.model

/** Why a request to our server failed. The same for every cloud feature. */
sealed interface CloudError {
    /** The server could not be reached. */
    data object Offline : CloudError

    /** Asked too often; [retryAfterSeconds] is how long the server wants us to wait. */
    data class TooManyRequests(val retryAfterSeconds: Int) : CloudError

    /** The user has to sign in again. */
    data object LoginExpired : CloudError

    /** Anything the user can't do something about. */
    data object Server : CloudError
}
