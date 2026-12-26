package com.armanmaurya.internetradio.ui.shared.viewmodels

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.core.system.FileSystemFacade
import com.armanmaurya.internetradio.core.system.SystemFacade
import com.armanmaurya.internetradio.data.backup.LibraryBackup
import com.armanmaurya.internetradio.data.backup.toBackupStation
import com.armanmaurya.internetradio.domain.library.repository.LibraryRepository
import com.armanmaurya.internetradio.domain.sync.model.FirstSyncChoice
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import com.google.gson.Gson
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject

/** Backs the station sync part of the Account screen. */
@HiltViewModel
class StationSyncViewModel @Inject constructor(
    private val syncRepository: StationSyncRepository,
    private val libraryRepository: LibraryRepository,
    private val fileSystemFacade: FileSystemFacade,
    private val systemFacade: SystemFacade
) : ViewModel() {

    val state: StateFlow<StationSyncState> =
        syncRepository.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StationSyncState.Off)

    private val _backupFailed = MutableStateFlow(false)
    /** True after the backup before replacing could not be saved; nothing was replaced. */
    val backupFailed: StateFlow<Boolean> = _backupFailed.asStateFlow()

    /** Turning it on starts the first sync, which may ask to add or replace. */
    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { syncRepository.setEnabled(enabled) }
    }

    fun syncNow() {
        viewModelScope.launch { syncRepository.sync() }
    }

    fun fixIds() {
        viewModelScope.launch { syncRepository.fixIds() }
    }

    fun addStations() {
        viewModelScope.launch { syncRepository.choose(FirstSyncChoice.ADD) }
    }

    /** Saves this device's library to [uri] first, and replaces it only if that worked. */
    fun replaceWithBackup(uri: Uri) {
        viewModelScope.launch {
            if (writeBackup(uri)) {
                _backupFailed.value = false
                syncRepository.choose(FirstSyncChoice.REPLACE)
            } else {
                _backupFailed.value = true
            }
        }
    }

    fun backupFailureShown() {
        _backupFailed.value = false
    }

    fun dontSync() = setEnabled(false)

    private suspend fun writeBackup(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val backup = LibraryBackup(
                exportedAt = Instant.now().toString(),
                appVersion = systemFacade.getAppVersionName(),
                stations = libraryRepository.getLibraryStations().map { it.toBackupStation() }
            )
            val stream = fileSystemFacade.openOutputStream(uri) ?: return@withContext false
            stream.bufferedWriter().use { Gson().toJson(backup, it) }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Backup before replacing failed", e)
            false
        }
    }

    private companion object {
        const val TAG = "StationSyncViewModel"
    }
}
