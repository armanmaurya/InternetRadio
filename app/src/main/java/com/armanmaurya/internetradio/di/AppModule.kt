package com.armanmaurya.internetradio.di

import android.content.Context
import androidx.room.Room
import com.armanmaurya.internetradio.data.local.RadioDatabase
import com.armanmaurya.internetradio.data.remote.HttpCachePolicy
import com.armanmaurya.internetradio.data.remote.RadioBrowserApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    /**
     * radio-browser.info runs multiple community servers.
     * de1.api.radio-browser.info is the primary stable endpoint.
     * For production, consider resolving a random server via DNS SRV lookup:
     * https://docs.radio-browser.info/#server-selection
     */
    private const val BASE_URL = "https://de1.api.radio-browser.info/"
    private const val APP_USER_AGENT = "InternetRadio/1.0"
    private const val CACHE_SIZE = 50 * 1024 * 1024L // 50 MB
    private const val HTTP_CACHE_DIR = "http_cache"

    @Provides
    @Singleton
    fun provideOkHttpClient(@ApplicationContext context: Context): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }

        // OkHttp must own its folder: when its index is corrupt it deletes everything in the folder.
        val cache = Cache(File(context.cacheDir, HTTP_CACHE_DIR), CACHE_SIZE)

        val cacheInterceptor = Interceptor { chain ->
            val request = chain.request()
            val response = chain.proceed(request)
            val cacheHeader = HttpCachePolicy.cacheControlFor(request.url.host, request.url.encodedPath, response.code)

            if (cacheHeader != null) {
                response.newBuilder()
                    .header("Cache-Control", cacheHeader)
                    .removeHeader("Pragma")
                    .build()
            } else {
                response
            }
        }

        return OkHttpClient.Builder()
            .cache(cache)
            .addInterceptor { chain ->
                val original = chain.request()
                val request = if (original.header("User-Agent") == null) {
                    original.newBuilder()
                        .header("User-Agent", APP_USER_AGENT)
                        .build()
                } else {
                    original
                }
                chain.proceed(request)
            }
            .addNetworkInterceptor(cacheInterceptor)
            .addInterceptor(logging)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    @Named("RadioBrowserRetrofit")
    fun provideRadioBrowserRetrofit(okHttpClient: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    @Provides
    @Singleton
    @Named("LrcLibRetrofit")
    fun provideLrcLibRetrofit(okHttpClient: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl("https://lrclib.net/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    @Provides
    @Singleton
    fun provideRadioBrowserApi(@Named("RadioBrowserRetrofit") retrofit: Retrofit): RadioBrowserApi =
        retrofit.create(RadioBrowserApi::class.java)

    @Provides
    @Singleton
    fun provideLrcLibApi(@Named("LrcLibRetrofit") retrofit: Retrofit): com.armanmaurya.internetradio.data.remote.LrcLibApi =
        retrofit.create(com.armanmaurya.internetradio.data.remote.LrcLibApi::class.java)

    @Provides
    @Singleton
    @Named("ITunesRetrofit")
    fun provideITunesRetrofit(okHttpClient: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl("https://itunes.apple.com/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    @Provides
    @Singleton
    fun provideITunesApiService(@Named("ITunesRetrofit") retrofit: Retrofit): com.armanmaurya.internetradio.data.remote.ITunesApiService =
        retrofit.create(com.armanmaurya.internetradio.data.remote.ITunesApiService::class.java)

    @Provides
    @Singleton
    fun provideRadioDatabase(@ApplicationContext context: Context): RadioDatabase =
        Room.databaseBuilder(
            context,
            RadioDatabase::class.java,
            "radio_database"
        )
        .addMigrations(*com.armanmaurya.internetradio.data.local.migration.DatabaseMigrations.ALL_MIGRATIONS)
        .build()

    @Provides
    @Singleton
    fun provideStationDao(database: RadioDatabase): com.armanmaurya.internetradio.data.local.dao.StationDao =
        database.stationDao

    @Provides
    @Singleton
    fun provideSyncDao(database: RadioDatabase): com.armanmaurya.internetradio.data.local.dao.SyncDao =
        database.syncDao

    @Provides
    @Singleton
    fun provideRecentStationDao(database: RadioDatabase): com.armanmaurya.internetradio.data.local.dao.RecentStationDao =
        database.recentStationDao

    @Provides
    @Singleton
    fun provideTrackHistoryDao(database: RadioDatabase): com.armanmaurya.internetradio.data.local.dao.TrackHistoryDao =
        database.trackHistoryDao

    @Provides
    @Singleton
    fun provideStarredTrackDao(database: RadioDatabase): com.armanmaurya.internetradio.data.local.dao.StarredTrackDao =
        database.starredTrackDao

    @Provides
    @Singleton
    fun provideScheduleDao(database: RadioDatabase): com.armanmaurya.internetradio.data.local.dao.ScheduleDao =
        database.scheduleDao

    @Provides
    @Singleton
    fun providePlayerLayoutDao(database: RadioDatabase): com.armanmaurya.internetradio.data.local.dao.PlayerLayoutDao =
        database.playerLayoutDao
}