package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.domain.account.usecase.DeviceSignInState
import com.armanmaurya.internetradio.domain.account.usecase.DeviceSignInUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Backs the TV page that signs in by scanning a QR code with a phone. */
@HiltViewModel
class DeviceSignInViewModel @Inject constructor(
    private val deviceSignIn: DeviceSignInUseCase
) : ViewModel() {

    private val _state = MutableStateFlow<DeviceSignInState>(DeviceSignInState.Starting)
    val state: StateFlow<DeviceSignInState> = _state.asStateFlow()

    private var job: Job? = null

    /** Gets a code and waits for approval; does nothing while that is already going on. */
    fun start() {
        if (job?.isActive == true) return
        restart()
    }

    /** Starts over with a new code, as after a denial or a failure. */
    fun restart() {
        job?.cancel()
        job = viewModelScope.launch {
            deviceSignIn().collect { _state.value = it }
        }
    }

    /** Stops asking the server, as when the page closes. */
    fun stop() {
        job?.cancel()
        job = null
        _state.value = DeviceSignInState.Starting
    }
}
