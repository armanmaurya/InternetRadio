package com.armanmaurya.internetradio.core.media.recorder.hls

import android.util.LruCache
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSource
import com.armanmaurya.internetradio.core.media.recorder.datasource.DataSpec
import com.armanmaurya.internetradio.core.media.recorder.datasource.readToEnd
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMediaPlaylist.EncryptionKey
import com.armanmaurya.internetradio.core.media.recorder.hls.playlist.HlsMediaPlaylist.Segment
import kotlinx.coroutines.delay
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** Loads a station's pieces, and decrypts them if they are encrypted. */
internal class HlsSegmentLoader(
    private val dataSourceFactory: DataSource.Factory,
    private val maxSegmentSize: Int = 50 * 1024 * 1024,
    /** After this it's better to connect to the station again, as nothing is recorded meanwhile. */
    private val maxRetryDurationMs: Long = 10_000L
) {
    /** Keys and initialization data by their address, as many pieces have the same. */
    private val cache = LruCache<String, ByteArray>(MAX_CACHE_ENTRIES)

    /** Throws an [IOException] if it doesn't work after a few tries either. Those are only for what fails quickly. */
    suspend fun load(segment: Segment): ByteArray {
        val start = TimeSource.Monotonic.markNow()
        var delayMs = FIRST_DELAY_MS
        repeat(MAX_TRIES - 1) {
            try {
                return loadOnce(segment)
            } catch (e: IOException) {
                if (e is SocketTimeoutException || start.elapsedNow() >= maxRetryDurationMs.milliseconds) throw e
                // Stopping the recording fails too, and then it ends here
                delay(delayMs)
                delayMs *= 2
            }
        }
        return loadOnce(segment)
    }

    /** What has to come before the audio in [segment], or null if it can stand alone. */
    suspend fun loadInitializationData(segment: Segment): ByteArray? {
        val initialization = segment.initializationSegment ?: return null
        return cached("${initialization.dataSpec.url}@${initialization.dataSpec.position}") { load(initialization) }
    }

    private fun loadOnce(segment: Segment): ByteArray {
        val source = dataSourceFactory.createDataSource()
        return read(segment.dataSpec, segment.encryptionKey?.let { Aes128DataSource(source, load(it), it.iv) } ?: source)
    }

    private fun load(key: EncryptionKey): ByteArray = cached(key.url) {
        read(DataSpec(key.url), dataSourceFactory.createDataSource()).also {
            if (it.size != KEY_SIZE) throw IOException("There is no key at ${key.url}")
        }
    }

    private fun read(dataSpec: DataSpec, source: DataSource): ByteArray = source.use {
        it.open(dataSpec)
        it.readToEnd(maxSegmentSize)
    }

    private inline fun cached(address: String, load: () -> ByteArray): ByteArray =
        cache[address] ?: load().also { cache.put(address, it) }

    private companion object {
        const val MAX_TRIES = 4
        const val FIRST_DELAY_MS = 500L
        const val MAX_CACHE_ENTRIES = 4
        const val KEY_SIZE = 16
    }
}
