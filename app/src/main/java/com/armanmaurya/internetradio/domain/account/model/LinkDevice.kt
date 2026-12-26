package com.armanmaurya.internetradio.domain.account.model

import com.armanmaurya.internetradio.domain.cloud.model.CloudError

/**
 * The code another device, such as a TV, shows to be linked to the account signed in here:
 * 8 letters without vowels or digits, shown as XXXX-XXXX. The server ignores case, spaces and
 * the dash, so typed or scanned text is cleaned up the same way before it is sent.
 */
object LinkCode {
    const val LENGTH = 8
    private const val ALPHABET = "BCDFGHJKLMNPQRSTVWXZ"

    /** Keeps only the letters a code can have, upper-cased, at most [LENGTH] of them. */
    fun normalize(input: String): String =
        input.uppercase().filter { it in ALPHABET }.take(LENGTH)

    fun isComplete(code: String): Boolean = code.length == LENGTH && code.all { it in ALPHABET }

    /** "WDJBMJHT" → "WDJB-MJHT"; shorter codes are split the same way as they are typed. */
    fun format(code: String): String =
        if (code.length <= LENGTH / 2) code else code.take(LENGTH / 2) + "-" + code.drop(LENGTH / 2)
}

/** A device waiting to be linked with [code], as the user is asked to confirm it. */
data class DeviceLinkRequest(
    val deviceName: String,
    val code: String,
    /** When the code expires, in epoch milliseconds; null if the server didn't say. */
    val expiresAt: Long?
)

sealed interface LookUpDeviceResult {
    data class Found(val request: DeviceLinkRequest) : LookUpDeviceResult

    /** Unknown, expired, already used or denied; the server doesn't say which. */
    data object InvalidCode : LookUpDeviceResult
    data class Failed(val error: CloudError) : LookUpDeviceResult
}

sealed interface LinkDeviceResult {
    data object Done : LinkDeviceResult

    /** Expired or used in the meantime. */
    data object InvalidCode : LinkDeviceResult
    data class Failed(val error: CloudError) : LinkDeviceResult
}
