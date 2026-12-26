package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.domain.account.model.AccountState
import com.armanmaurya.internetradio.domain.account.model.DeviceLinkRequest
import com.armanmaurya.internetradio.domain.account.model.LinkCode
import com.armanmaurya.internetradio.domain.account.model.LinkDeviceResult
import com.armanmaurya.internetradio.domain.account.model.LookUpDeviceResult
import com.armanmaurya.internetradio.domain.account.repository.AccountRepository
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface LinkTvStep {
    /** Typing the code the TV shows. */
    data object Enter : LinkTvStep

    /** Asking the user whether to link the device found for the code. */
    data class Confirm(val request: DeviceLinkRequest) : LinkTvStep

    data class Linked(val deviceName: String) : LinkTvStep
    data class Denied(val deviceName: String) : LinkTvStep
}

sealed interface LinkTvError {
    /** Unknown, expired or already used. */
    data object InvalidCode : LinkTvError
    data class Cloud(val error: CloudError) : LinkTvError
}

data class LinkTvUiState(
    /** Only the code's letters, upper-cased, without the dash. */
    val code: String = "",
    val step: LinkTvStep = LinkTvStep.Enter,
    val isBusy: Boolean = false,
    val error: LinkTvError? = null
) {
    val canLookUp: Boolean get() = !isBusy && LinkCode.isComplete(code)
}

/**
 * Backs "Link a TV": the code is typed, or comes from the QR code the TV shows, then the device
 * it belongs to is shown, and the user links it or turns it away. Nothing is linked without that
 * confirmation, so a QR code someone else made can't sign their TV in to this account unseen.
 */
@HiltViewModel
class LinkTvViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    /** Null until the saved login has been read. */
    val accountState: StateFlow<AccountState?> =
        accountRepository.state.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _uiState = MutableStateFlow(
        LinkTvUiState(code = LinkCode.normalize(savedStateHandle.get<String>(ARG_CODE).orEmpty()))
    )
    val uiState: StateFlow<LinkTvUiState> = _uiState.asStateFlow()

    init {
        // A scanned code is looked up as soon as there is an account to link it to.
        if (LinkCode.isComplete(_uiState.value.code)) {
            viewModelScope.launch {
                accountRepository.state.first { it is AccountState.SignedIn }
                lookUp()
            }
        }
    }

    /** Accepts typed or pasted text, and looks the code up as soon as it is complete. */
    fun setCode(input: String) {
        val state = _uiState.value
        if (state.isBusy || state.step != LinkTvStep.Enter) return
        val code = LinkCode.normalize(input)
        if (code == state.code) return
        _uiState.update { it.copy(code = code, error = null) }
        if (LinkCode.isComplete(code)) lookUp()
    }

    fun lookUp() {
        val state = _uiState.value
        if (!state.canLookUp || state.step != LinkTvStep.Enter) return
        _uiState.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch {
            when (val result = accountRepository.lookUpDevice(state.code)) {
                is LookUpDeviceResult.Found -> _uiState.update {
                    it.copy(isBusy = false, step = LinkTvStep.Confirm(result.request))
                }
                LookUpDeviceResult.InvalidCode -> _uiState.update {
                    it.copy(isBusy = false, error = LinkTvError.InvalidCode)
                }
                is LookUpDeviceResult.Failed -> _uiState.update {
                    it.copy(isBusy = false, error = LinkTvError.Cloud(result.error))
                }
            }
        }
    }

    fun link() = answer(approve = true)

    fun deny() = answer(approve = false)

    /** Back from confirming to typing, keeping the code so a typo is easy to fix. */
    fun editCode() {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(step = LinkTvStep.Enter, error = null) }
    }

    private fun answer(approve: Boolean) {
        val state = _uiState.value
        val confirm = state.step as? LinkTvStep.Confirm ?: return
        if (state.isBusy) return
        _uiState.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch {
            val name = confirm.request.deviceName
            when (val result = accountRepository.linkDevice(confirm.request.code, approve)) {
                LinkDeviceResult.Done -> _uiState.update {
                    it.copy(isBusy = false, step = if (approve) LinkTvStep.Linked(name) else LinkTvStep.Denied(name))
                }
                // Expired while the user was deciding: back to the code, which the TV has replaced.
                LinkDeviceResult.InvalidCode -> _uiState.update {
                    it.copy(isBusy = false, step = LinkTvStep.Enter, code = "", error = LinkTvError.InvalidCode)
                }
                is LinkDeviceResult.Failed -> _uiState.update {
                    it.copy(isBusy = false, error = LinkTvError.Cloud(result.error))
                }
            }
        }
    }

    companion object {
        const val ARG_CODE = "code"
    }
}
