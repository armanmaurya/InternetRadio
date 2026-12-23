package com.armanmaurya.internetradio.domain.account.model

import com.armanmaurya.internetradio.domain.cloud.model.CloudError

sealed interface SendCodeResult {
    data object Sent : SendCodeResult
    data object InvalidEmail : SendCodeResult
    data class Failed(val error: CloudError) : SendCodeResult
}

sealed interface VerifyCodeResult {
    data object SignedIn : VerifyCodeResult

    /** Wrong, expired or already used; the server doesn't say which. */
    data object WrongCode : VerifyCodeResult
    data class Failed(val error: CloudError) : VerifyCodeResult
}

sealed interface DeleteAccountResult {
    data object Deleted : DeleteAccountResult
    data class Failed(val error: CloudError) : DeleteAccountResult
}
