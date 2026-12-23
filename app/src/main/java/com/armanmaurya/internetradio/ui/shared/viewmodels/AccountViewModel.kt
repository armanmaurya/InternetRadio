package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.account.model.DeleteAccountResult
import com.armanmaurya.internetradio.domain.account.model.SendCodeResult
import com.armanmaurya.internetradio.domain.account.model.VerifyCodeResult
import com.armanmaurya.internetradio.domain.account.repository.AccountRepository
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

const val SIGN_IN_CODE_LENGTH = 6

sealed interface SignInError {
    data object InvalidEmail : SignInError
    data object WrongCode : SignInError
    data class Cloud(val error: CloudError) : SignInError
}

data class SignInUiState(
    val email: String = "",
    val code: String = "",
    val isSending: Boolean = false,
    val isVerifying: Boolean = false,
    val error: SignInError? = null,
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

data class DeleteAccountUiState(
    val isDeleting: Boolean = false,
    val error: CloudError? = null
)

/** Backs the Settings account card, and the email and code screens, which share one instance. */
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    val isAvailable: Boolean = accountRepository.isAvailable

    /** Null until the saved login has been read. */
    val accountState: StateFlow<AccountState?> =
        accountRepository.state.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // The email survives process death so a restored code screen still knows its address.
    private val _uiState = MutableStateFlow(SignInUiState(email = savedStateHandle[KEY_EMAIL] ?: ""))
    val uiState: StateFlow<SignInUiState> = _uiState.asStateFlow()

    private val _codeSent = Channel<Unit>(Channel.CONFLATED)
    /** Emits once when the first code is on its way and the code screen should open. */
    val codeSent: Flow<Unit> = _codeSent.receiveAsFlow()

    private val _deleteState = MutableStateFlow(DeleteAccountUiState())
    val deleteState: StateFlow<DeleteAccountUiState> = _deleteState.asStateFlow()

    private var resendTimer: Job? = null

    /** The address the last code went to. */
    private var codeSentTo: String? = null

    init {
        viewModelScope.launch {
            val state = accountRepository.state.first()
            if (state is AccountState.LoginExpired && _uiState.value.email.isEmpty()) {
                setEmail(state.account.email)
            }
        }
    }

    fun setEmail(email: String) {
        savedStateHandle[KEY_EMAIL] = email
        _uiState.update { it.copy(email = email, error = null) }
    }

    fun sendCode() {
        val state = _uiState.value
        if (!state.canSend) return
        // Back from the code step with the same address: the code already sent still works
        if (state.email.trim() == codeSentTo && state.resendSeconds > 0) {
            _codeSent.trySend(Unit)
            return
        }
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
        _uiState.update { it.copy(code = code, error = null) }
        verifyCode()
    }

    fun verifyCode() {
        val state = _uiState.value
        if (!state.canVerify) return
        _uiState.update { it.copy(isVerifying = true, error = null) }
        viewModelScope.launch {
            val error = when (val result = accountRepository.verifyCode(state.email.trim(), state.code)) {
                VerifyCodeResult.SignedIn -> null
                VerifyCodeResult.WrongCode -> SignInError.WrongCode
                is VerifyCodeResult.Failed -> SignInError.Cloud(result.error)
            }
            _uiState.update {
                it.copy(
                    isVerifying = false,
                    error = error,
                    // Kept after a connection problem, so it can be tried again
                    code = if (error == SignInError.WrongCode) "" else it.code
                )
            }
        }
    }

    fun signOut() {
        viewModelScope.launch { accountRepository.signOut() }
    }

    fun deleteAccount() {
        if (_deleteState.value.isDeleting) return
        _deleteState.value = DeleteAccountUiState(isDeleting = true)
        viewModelScope.launch {
            val result = accountRepository.deleteAccount()
            _deleteState.value = DeleteAccountUiState(
                // An expired login is shown by accountState, and would be out of date after signing in
                error = (result as? DeleteAccountResult.Failed)?.error?.takeIf { it != CloudError.LoginExpired }
            )
        }
    }

    fun clearDeleteError() = _deleteState.update { it.copy(error = null) }

    private fun requestCode(onSent: () -> Unit) {
        _uiState.update { it.copy(isSending = true, code = "", error = null) }
        viewModelScope.launch {
            val email = _uiState.value.email.trim()
            val result = accountRepository.sendCode(email)
            val error = when (result) {
                SendCodeResult.Sent -> null
                SendCodeResult.InvalidEmail -> SignInError.InvalidEmail
                is SendCodeResult.Failed -> SignInError.Cloud(result.error)
            }
            _uiState.update { it.copy(isSending = false, error = error) }
            if (error == null) {
                codeSentTo = email
                startResendTimer(RESEND_WAIT_SECONDS)
                onSent()
            } else if (result is SendCodeResult.Failed && result.error is CloudError.TooManyRequests) {
                startResendTimer((result.error as CloudError.TooManyRequests).retryAfterSeconds)
            }
        }
    }

    private fun startResendTimer(seconds: Int) {
        resendTimer?.cancel()
        _uiState.update { it.copy(resendSeconds = seconds) }
        resendTimer = viewModelScope.launch {
            while (_uiState.value.resendSeconds > 0) {
                delay(1_000)
                _uiState.update { it.copy(resendSeconds = it.resendSeconds - 1) }
            }
        }
    }

    companion object {
        const val RESEND_WAIT_SECONDS = 60
        private const val KEY_EMAIL = "email"
    }
}
