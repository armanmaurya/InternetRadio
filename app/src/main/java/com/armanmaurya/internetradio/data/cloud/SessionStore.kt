package com.armanmaurya.internetradio.data.cloud

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** The saved login. [token] is null once the server has ended it. */
data class CloudSession(val accountId: String, val email: String, val token: String?) {
    // Keeps the token out of logs and crash reports
    override fun toString() = "CloudSession(accountId=$accountId, signedIn=${token != null})"
}

/** Keeps the login in a file that Android never backs up or copies to another device. */
@Singleton
class SessionStore(private val dataStore: DataStore<Preferences>) {

    @Inject
    constructor(@ApplicationContext context: Context) : this(
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            produceFile = { File(context.noBackupFilesDir, "cloud_session.preferences_pb") }
        )
    )

    val session: Flow<CloudSession?> = dataStore.data.map { preferences ->
        CloudSession(
            accountId = preferences[ACCOUNT_ID] ?: return@map null,
            email = preferences[EMAIL] ?: return@map null,
            token = preferences[TOKEN]
        )
    }.distinctUntilChanged()

    /** Whether the user turned on station sync for this login's account. */
    val stationSync: Flow<Boolean> = dataStore.data.map { it[STATION_SYNC] == true }.distinctUntilChanged()

    suspend fun setStationSync(enabled: Boolean) {
        dataStore.edit { it[STATION_SYNC] = enabled }
    }

    /** The batch number of the last sync request sent with this login; 0 before the first. */
    suspend fun lastBatch(): Long = dataStore.data.first()[LAST_BATCH] ?: 0

    /** Counts the next sync request, as the server wants them numbered from 1 in each login. */
    suspend fun nextBatch(): Long {
        var next = 0L
        dataStore.edit {
            next = (it[LAST_BATCH] ?: 0) + 1
            it[LAST_BATCH] = next
        }
        return next
    }

    suspend fun save(accountId: String, email: String, token: String) {
        dataStore.edit {
            // A new login counts sync requests from 1 again; another account starts with sync off.
            it.remove(LAST_BATCH)
            if (it[ACCOUNT_ID] != accountId) it.remove(STATION_SYNC)
            it[ACCOUNT_ID] = accountId
            it[EMAIL] = email
            it[TOKEN] = token
        }
    }

    /** Drops [token] but remembers whose it was. Does nothing if the user has a newer login. */
    suspend fun expire(token: String) {
        dataStore.edit { if (it[TOKEN] == token) it.remove(TOKEN) }
    }

    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        val ACCOUNT_ID = stringPreferencesKey("account_id")
        val EMAIL = stringPreferencesKey("email")
        val TOKEN = stringPreferencesKey("token")
        val STATION_SYNC = booleanPreferencesKey("station_sync")
        val LAST_BATCH = longPreferencesKey("last_batch")
    }
}
