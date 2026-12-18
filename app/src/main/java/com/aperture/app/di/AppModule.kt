package com.aperture.app.di

import android.content.Context
import androidx.room.Room
import com.aperture.app.data.local.ApertureDatabase
import com.aperture.app.data.local.LibraryDao
import com.aperture.app.data.local.ProviderDao
import com.aperture.app.data.local.RecentSearchDao
import com.aperture.app.data.local.WatchProgressDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(@ApplicationContext context: Context): OkHttpClient {
        val cacheDir = File(context.cacheDir, "http_cache")
        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        }
        return OkHttpClient.Builder()
            .cache(Cache(cacheDir, 25L * 1024L * 1024L))
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .build()
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ApertureDatabase =
        Room.databaseBuilder(
            context,
            ApertureDatabase::class.java,
            "aperture.db",
        ).fallbackToDestructiveMigration(true).build()

    @Provides
    fun provideLibraryDao(db: ApertureDatabase): LibraryDao = db.libraryDao()

    @Provides
    fun provideWatchProgressDao(db: ApertureDatabase): WatchProgressDao = db.watchProgressDao()

    @Provides
    fun provideProviderDao(db: ApertureDatabase): ProviderDao = db.providerDao()

    @Provides
    fun provideRecentSearchDao(db: ApertureDatabase): RecentSearchDao = db.recentSearchDao()
}
