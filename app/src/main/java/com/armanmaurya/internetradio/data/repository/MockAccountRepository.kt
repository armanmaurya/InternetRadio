package com.armanmaurya.internetradio.data.repository

import com.armanmaurya.internetradio.domain.account.repository.AccountRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stand-in until a backend exists: sends nothing, accepts every code except [REJECTED_CODE],
 * and forgets the user when the app process ends.
 */
@Singleton
class MockAccountRepository @Inject constructor() : AccountRepository {

    private val _signedInEmail = MutableStateFlow<String?>(null)
    override val signedInEmail: StateFlow<String?> = _signedInEmail.asStateFlow()

    override suspend fun sendCode(email: String) {
        delay(FAKE_NETWORK_MS)
    }

    override suspend fun verifyCode(email: String, code: String): Boolean {
        delay(FAKE_NETWORK_MS)
        if (code == REJECTED_CODE) return false
        _signedInEmail.value = email
        return true
    }

    override fun signOut() {
        _signedInEmail.value = null
    }

    companion object {
        const val REJECTED_CODE = "000000"
        private const val FAKE_NETWORK_MS = 1_000L
    }
}
