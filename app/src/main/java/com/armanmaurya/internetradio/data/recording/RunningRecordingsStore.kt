package com.armanmaurya.internetradio.data.recording

import android.content.Context
import androidx.core.content.edit
import com.armanmaurya.internetradio.domain.model.RadioStation
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Remembers what is being recorded, so it can go on after Android closes the app in the middle of it,
 * for example because memory ran short. For each station it keeps what the file name starts with.
 */
@Singleton
class RunningRecordingsStore @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("running_recordings", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun save(recordings: Map<RadioStation, String>) = preferences.edit {
        clear()
        recordings.forEach { (station, fileNamePrefix) -> putString(gson.toJson(station), fileNamePrefix) }
    }

    fun load(): Map<RadioStation, String> = preferences.all.entries.associate { (station, fileNamePrefix) ->
        gson.fromJson(station, RadioStation::class.java) to fileNamePrefix.toString()
    }
}
