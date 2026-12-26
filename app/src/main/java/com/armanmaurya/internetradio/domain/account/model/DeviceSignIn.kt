package com.armanmaurya.internetradio.domain.account.model

import com.armanmaurya.internetradio.domain.cloud.model.CloudError

/**
 * A sign-in waiting to be approved on another device: this device shows [userCode] and a QR
 * code of [verificationUriComplete], and asks the server every [intervalSeconds] whether it is
 * approved. [deviceCode] is the secret this device asks with; it is never shown.
 */
data class DeviceSignIn(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val verificationUriComplete: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int
)

sealed interface StartDeviceSignInResult {
    data class Started(val signIn: DeviceSignIn) : StartDeviceSignInResult
    data class Failed(val error: CloudError) : StartDeviceSignInResult
}

sealed interface DeviceSignInPoll {
    /** Not approved yet. */
    data object Pending : DeviceSignInPoll

    /** Asking too often: wait 5 seconds longer between polls from now on. */
    data object SlowDown : DeviceSignInPoll

    /** Expired, unknown or already used: start again with a new code. */
    data object Expired : DeviceSignInPoll

    /** The user denied it on the other device. */
    data object Denied : DeviceSignInPoll

    /** Approved: this device is signed in now. */
    data object SignedIn : DeviceSignInPoll

    data class Failed(val error: CloudError) : DeviceSignInPoll
}
