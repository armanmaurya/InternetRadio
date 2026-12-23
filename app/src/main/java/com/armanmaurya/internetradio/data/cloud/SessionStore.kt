package com.armanmaurya.internetradio.data.cloud

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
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

    suspend fun save(accountId: String, email: String, token: String) {
        dataStore.edit {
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
    }
}
