package com.armanmaurya.internetradio.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.armanmaurya.internetradio.data.local.dao.StarredTrackDao
import com.armanmaurya.internetradio.data.local.dao.StationDao
import com.armanmaurya.internetradio.data.local.dao.SyncDao
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Decides when to sync while the app runs, with as few requests as it can: when the user opens the
 * app or turns sync on, every 15 minutes while the app is on screen, shortly after the library or
 * a saved song changes, and when the connection comes back after an offline attempt. In the
 * background it only sends changes made here. After server errors it waits longer each time. Syncs
 * the user asks for go to the repository directly and never wait.
 */
@Singleton
class StationSyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: StationSyncRepository,
    private val stationDao: StationDao,
    private val starredTrackDao: StarredTrackDao,
    private val syncDao: SyncDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start() {
        scope.launch {
            StationSyncTiming(repository).run(
                onScreen = appOnScreen().stateIn(scope, SharingStarted.Eagerly, false),
                libraryChanges = merge(
                    stationDao.getFavoritesByCustomOrder().drop(1),
                    starredTrackDao.changes().drop(1),
                    // Choosing this device's version changes nothing in the library, but has to be sent.
                    syncDao.conflictsFlow().drop(1)
                ),
                networkAvailable = networkAvailable()
            )
        }
    }

    private fun appOnScreen(): Flow<Boolean> = callbackFlow {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> trySend(true)
                Lifecycle.Event.ON_STOP -> trySend(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        awaitClose { lifecycle.removeObserver(observer) }
    }.flowOn(Dispatchers.Main) // Lifecycle observers can only be changed on the main thread.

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
}
