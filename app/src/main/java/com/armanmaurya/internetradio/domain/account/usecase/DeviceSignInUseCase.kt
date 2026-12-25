package com.armanmaurya.internetradio.domain.account.usecase

import com.armanmaurya.internetradio.domain.account.model.DeviceSignIn
import com.armanmaurya.internetradio.domain.account.model.DeviceSignInPoll
import com.armanmaurya.internetradio.domain.account.model.StartDeviceSignInResult
import com.armanmaurya.internetradio.domain.account.repository.AccountRepository
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

/** Where signing in by approving on another device stands, as the TV shows it. */
sealed interface DeviceSignInState {
    /** Getting a code from the server. */
    data object Starting : DeviceSignInState

    /**
     * Showing [signIn]'s code until it is approved. [error] is a problem asking the server, such
     * as no connection; asking goes on, so it clears by itself.
     */
    data class Waiting(val signIn: DeviceSignIn, val error: CloudError? = null) : DeviceSignInState

    /** The user denied it; starting again needs the user to ask. */
    data object Denied : DeviceSignInState

    /** No code could be got; trying again needs the user to ask. */
    data class Failed(val error: CloudError) : DeviceSignInState

    data object SignedIn : DeviceSignInState
}

/**
 * Signs this device in by approving it on another one (RFC 8628). It shows a code, asks the
 * server every interval, waits 5 seconds longer each time it is told to slow down, and gets a
 * new code whenever one expires, so the screen can stay open as long as the user likes. The
 * flow ends once signed in, denied, or when no code can be got.
 */
class DeviceSignInUseCase @Inject constructor(private val accountRepository: AccountRepository) {

    /** Set by tests, to follow virtual time. */
    internal var now: () -> Long = System::currentTimeMillis

    operator fun invoke(): Flow<DeviceSignInState> = flow {
        emit(DeviceSignInState.Starting)
        while (true) {
            val signIn = when (val start = accountRepository.startDeviceSignIn()) {
                is StartDeviceSignInResult.Started -> start.signIn
                is StartDeviceSignInResult.Failed -> {
                    emit(DeviceSignInState.Failed(start.error))
                    return@flow
                }
            }
            emit(DeviceSignInState.Waiting(signIn))
            val expiresAt = now() + signIn.expiresInSeconds * 1000L
            var intervalSeconds = signIn.intervalSeconds
            var error: CloudError? = null
            while (true) {
                delay(intervalSeconds * 1000L)
                // Offline, the server can't say the code expired, so the time it was given for decides.
                if (now() >= expiresAt) break
                when (val poll = accountRepository.pollDeviceSignIn(signIn)) {
                    DeviceSignInPoll.Pending -> error = null
                    DeviceSignInPoll.SlowDown -> intervalSeconds += SLOW_DOWN_SECONDS
                    DeviceSignInPoll.Expired -> break
                    DeviceSignInPoll.Denied -> {
                        emit(DeviceSignInState.Denied)
                        return@flow
                    }
                    DeviceSignInPoll.SignedIn -> {
                        emit(DeviceSignInState.SignedIn)
                        return@flow
                    }
                    is DeviceSignInPoll.Failed -> {
                        error = poll.error
                        if (poll.error is CloudError.TooManyRequests) {
                            intervalSeconds = maxOf(intervalSeconds, poll.error.retryAfterSeconds)
                        }
                    }
                }
                emit(DeviceSignInState.Waiting(signIn, error))
            }
        }
    }

    private companion object {
        const val SLOW_DOWN_SECONDS = 5
    }
}
