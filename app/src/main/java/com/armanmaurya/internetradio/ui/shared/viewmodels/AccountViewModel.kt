package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.domain.account.repository.AccountRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

const val SIGN_IN_CODE_LENGTH = 6

data class SignInUiState(
    val email: String = "",
    val code: String = "",
    val isSending: Boolean = false,
    val isVerifying: Boolean = false,
    val isCodeWrong: Boolean = false,
    /** Seconds until another code can be requested; 0 when it can be now. */
    val resendSeconds: Int = 0
) {
    val canSend: Boolean get() = !isSending && EMAIL_REGEX.matches(email.trim())
    val canVerify: Boolean get() = !isVerifying && !isSending && code.length == SIGN_IN_CODE_LENGTH
    val canResend: Boolean get() = !isSending && !isVerifying && resendSeconds == 0

    private companion object {
        val EMAIL_REGEX = Regex("""[^\s@]+@[^\s@.]+(\.[^\s@.]+)+""")
    }
}

/** Backs the Settings account card, and the email and code screens, which share one instance. */
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    val signedInEmail: StateFlow<String?> = accountRepository.signedInEmail

    // The email survives process death so a restored code screen still knows its address.
    private val _uiState = MutableStateFlow(SignInUiState(email = savedStateHandle[KEY_EMAIL] ?: ""))
    val uiState: StateFlow<SignInUiState> = _uiState.asStateFlow()

    private val _codeSent = Channel<Unit>(Channel.CONFLATED)
    /** Emits once when the first code is on its way and the code screen should open. */
    val codeSent: Flow<Unit> = _codeSent.receiveAsFlow()

    private var resendTimer: Job? = null

    fun setEmail(email: String) {
        savedStateHandle[KEY_EMAIL] = email
        _uiState.update { it.copy(email = email) }
    }

    fun sendCode() {
        if (!_uiState.value.canSend) return
        requestCode { _codeSent.trySend(Unit) }
    }

    fun resendCode() {
        if (!_uiState.value.canResend) return
        requestCode {}
    }

    /** Accepts typed or pasted text, and verifies as soon as the code is complete. */
    fun setCode(input: String) {
        val state = _uiState.value
        if (state.isVerifying || state.isSending) return
        val code = input.filter { it in '0'..'9' }.take(SIGN_IN_CODE_LENGTH)
        if (code == state.code) return
        _uiState.update { it.copy(code = code, isCodeWrong = false) }
        verifyCode()
    }

    fun verifyCode() {
        val state = _uiState.value
        if (!state.canVerify) return
        _uiState.update { it.copy(isVerifying = true) }
        viewModelScope.launch {
            val isCorrect = accountRepository.verifyCode(state.email.trim(), state.code)
            _uiState.update {
                it.copy(
                    isVerifying = false,
                    isCodeWrong = !isCorrect,
                    code = if (isCorrect) it.code else ""
                )
            }
        }
    }

    fun signOut() = accountRepository.signOut()

    private fun requestCode(onSent: () -> Unit) {
        _uiState.update { it.copy(isSending = true, code = "", isCodeWrong = false) }
        viewModelScope.launch {
            accountRepository.sendCode(_uiState.value.email.trim())
            _uiState.update { it.copy(isSending = false) }
            startResendTimer()
            onSent()
        }
    }

    private fun startResendTimer() {
        resendTimer?.cancel()
        _uiState.update { it.copy(resendSeconds = RESEND_WAIT_SECONDS) }
        resendTimer = viewModelScope.launch {
            while (_uiState.value.resendSeconds > 0) {
                delay(1_000)
                _uiState.update { it.copy(resendSeconds = it.resendSeconds - 1) }
            }
        }
    }

    companion object {
        const val RESEND_WAIT_SECONDS = 30
        private const val KEY_EMAIL = "email"
    }
}
