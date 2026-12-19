package com.aperture.app.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aperture.app.R
import com.aperture.app.data.local.ApertureDatabase
import com.aperture.app.data.local.DownloadDao
import com.aperture.app.data.local.LibraryDao
import com.aperture.app.data.local.ProviderDao
import com.aperture.app.data.local.RecentSearchDao
import com.aperture.app.data.local.WatchProgressDao
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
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

    private val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `downloads` (
                    `downloadId` INTEGER NOT NULL,
                    `subjectId` TEXT NOT NULL,
                    `detailPath` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `posterUrl` TEXT NOT NULL,
                    `backdropUrl` TEXT NOT NULL,
                    `categoryValue` INTEGER NOT NULL,
                    `season` INTEGER NOT NULL,
                    `episode` INTEGER NOT NULL,
                    `qualityLabel` TEXT NOT NULL,
                    `audioLabel` TEXT NOT NULL,
                    `subtitleLabel` TEXT NOT NULL,
                    `subtitleDownloadId` INTEGER NOT NULL,
                    `relativePath` TEXT NOT NULL,
                    `fileName` TEXT NOT NULL,
                    `sizeBytes` INTEGER NOT NULL,
                    `createdAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`downloadId`)
                )
                """.trimIndent(),
            )
        }
    }

    private val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `library_items_new` (
                    `subjectId` TEXT NOT NULL,
                    `detailPath` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `posterUrl` TEXT NOT NULL,
                    `backdropUrl` TEXT NOT NULL,
                    `releaseYear` TEXT NOT NULL,
                    `rating` TEXT NOT NULL,
                    `categoryValue` INTEGER NOT NULL,
                    `genresCsv` TEXT NOT NULL,
                    `inWatchlist` INTEGER NOT NULL,
                    `isFavorite` INTEGER NOT NULL,
                    `addedAtMs` INTEGER NOT NULL,
                    `profileId` TEXT NOT NULL,
                    PRIMARY KEY(`profileId`, `subjectId`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO `library_items_new` (
                    `subjectId`, `detailPath`, `title`, `posterUrl`, `backdropUrl`,
                    `releaseYear`, `rating`, `categoryValue`, `genresCsv`,
                    `inWatchlist`, `isFavorite`, `addedAtMs`, `profileId`
                )
                SELECT
                    `subjectId`, `detailPath`, `title`, `posterUrl`, `backdropUrl`,
                    `releaseYear`, `rating`, `categoryValue`, `genresCsv`,
                    `inWatchlist`, `isFavorite`, `addedAtMs`, 'local'
                FROM `library_items`
                """.trimIndent(),
            )
            db.execSQL("DROP TABLE `library_items`")
            db.execSQL("ALTER TABLE `library_items_new` RENAME TO `library_items`")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `watch_progress_new` (
                    `key` TEXT NOT NULL,
                    `subjectId` TEXT NOT NULL,
                    `detailPath` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `posterUrl` TEXT NOT NULL,
                    `backdropUrl` TEXT NOT NULL,
                    `categoryValue` INTEGER NOT NULL,
                    `season` INTEGER NOT NULL,
                    `episode` INTEGER NOT NULL,
                    `positionMs` INTEGER NOT NULL,
                    `durationMs` INTEGER NOT NULL,
                    `lastWatchedAtMs` INTEGER NOT NULL,
                    `completed` INTEGER NOT NULL,
                    `profileId` TEXT NOT NULL,
                    PRIMARY KEY(`profileId`, `key`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO `watch_progress_new` (
                    `key`, `subjectId`, `detailPath`, `title`, `posterUrl`, `backdropUrl`,
                    `categoryValue`, `season`, `episode`, `positionMs`, `durationMs`,
                    `lastWatchedAtMs`, `completed`, `profileId`
                )
                SELECT
                    `key`, `subjectId`, `detailPath`, `title`, `posterUrl`, `backdropUrl`,
                    `categoryValue`, `season`, `episode`, `positionMs`, `durationMs`,
                    `lastWatchedAtMs`, `completed`, 'local'
                FROM `watch_progress`
                """.trimIndent(),
            )
            db.execSQL("DROP TABLE `watch_progress`")
            db.execSQL("ALTER TABLE `watch_progress_new` RENAME TO `watch_progress`")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `recent_searches_new` (
                    `query` TEXT NOT NULL,
                    `timestampMs` INTEGER NOT NULL,
                    `profileId` TEXT NOT NULL,
                    PRIMARY KEY(`profileId`, `query`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO `recent_searches_new` (`query`, `timestampMs`, `profileId`)
                SELECT `query`, `timestampMs`, 'local'
                FROM `recent_searches`
                """.trimIndent(),
            )
            db.execSQL("DROP TABLE `recent_searches`")
            db.execSQL("ALTER TABLE `recent_searches_new` RENAME TO `recent_searches`")
        }
    }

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
        )
            .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
            .fallbackToDestructiveMigration(true)
            .build()

    @Provides
    fun provideLibraryDao(db: ApertureDatabase): LibraryDao = db.libraryDao()

    @Provides
    fun provideWatchProgressDao(db: ApertureDatabase): WatchProgressDao = db.watchProgressDao()

    @Provides
    fun provideProviderDao(db: ApertureDatabase): ProviderDao = db.providerDao()

    @Provides
    fun provideRecentSearchDao(db: ApertureDatabase): RecentSearchDao = db.recentSearchDao()

    @Provides
    fun provideDownloadDao(db: ApertureDatabase): DownloadDao = db.downloadDao()

    @Provides
    @Singleton
    fun provideFirebaseAuth(): FirebaseAuth = Firebase.auth

    @Provides
    @Singleton
    fun provideFirebaseFirestore(@ApplicationContext context: Context): FirebaseFirestore =
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
}
