package com.armanmaurya.internetradio.di

import com.armanmaurya.internetradio.BuildConfig
import com.armanmaurya.internetradio.data.cloud.CloudClient
import com.armanmaurya.internetradio.data.cloud.SessionStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object CloudModule {
    @Provides
    @Singleton
    fun provideCloudClient(okHttpClient: OkHttpClient, sessionStore: SessionStore): CloudClient =
        CloudClient(BuildConfig.CLOUD_URL, okHttpClient, sessionStore)
}
