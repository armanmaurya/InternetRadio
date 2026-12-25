package com.armanmaurya.internetradio.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.armanmaurya.internetradio.data.local.dao.StationDao
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Decides when to sync while the app runs: when sync turns on or the app starts, shortly after
 * the library changes, when the connection comes back after an offline attempt, and every 15
 * minutes to pick up changes from other devices.
 */
@Singleton
class StationSyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: StationSyncRepository,
    private val stationDao: StationDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            repository.state.map { it is StationSyncState.On }.distinctUntilChanged().collectLatest { on ->
                if (!on) return@collectLatest
                repository.sync()
                coroutineScope {
                    launch {
                        stationDao.getFavoritesByCustomOrder().drop(1).debounce(AFTER_CHANGE).collect {
                            repository.sync(onlyIfChanged = true)
                        }
                    }
                    launch {
                        networkAvailable().collect {
                            val state = repository.state.first()
                            if (state is StationSyncState.On && state.error == CloudError.Offline) repository.sync()
                        }
                    }
                    launch {
                        while (true) {
                            delay(EVERY)
                            repository.sync()
                        }
                    }
                }
            }
        }
    }

    private fun networkAvailable(): Flow<Unit> = callbackFlow {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(Unit)
            }
        }
        manager.registerDefaultNetworkCallback(callback)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }

    private companion object {
        val AFTER_CHANGE = 2.seconds
        val EVERY = 15.minutes
    }
}
