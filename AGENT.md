# AGENT.md — Aperture Project Guide

This document describes the architecture, file layout, data flow, and build conventions for **Aperture** (Android Media Platform) so future contributors and AI agents can make safe, consistent changes.

---

## 1. Tech Stack & Build Configuration

- **Language & UI**: Kotlin, Jetpack Compose, Material 3 (black-first `#000000` / `#0A0A0A` / charcoal surfaces with translucent glass panels)
- **DI**: Hilt (`@HiltAndroidApp`, `@AndroidEntryPoint`, `@HiltViewModel`)
- **Networking**: OkHttp + `kotlinx.serialization`
- **Local Persistence**: Room (`ApertureDatabase`, version `2`) + DataStore Preferences (`UserPreferencesRepository`)
- **Media Playback**: AndroidX Media3 (`ExoPlayer`, HLS, DASH, `OkHttpDataSource`)
- **Image Loading**: Coil (`ApertureApp` implements `ImageLoaderFactory`)
- **Min/Compile/Target SDK**: `26` / `35` / `35` (`app/build.gradle.kts`)
- **R8 & Signing**:
  - `android.enableR8.fullMode=true` in `gradle.properties`
  - `isMinifyEnabled = true`, `isShrinkResources = true` for `release` in `app/build.gradle.kts`
  - Keep rules for `kotlinx.serialization` in `app/proguard-rules.pro`
  - Release signing reads `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`

---

## 2. Project Structure (`app/src/main/java/com/aperture/app/`)

```text
com.aperture.app/
├── ApertureApp.kt                  # Application class: Coil ImageLoader + AppLogger crash handler
├── MainActivity.kt                 # Single-activity Compose host + SplashScreen + StartupViewModel
├── di/
│   └── AppModule.kt                # Hilt singleton bindings: Json, OkHttpClient, Room DB, DAOs
├── data/
│   ├── logging/
│   │   └── AppLogger.kt            # 4 MB rotating file logger + global UncaughtExceptionHandler
│   ├── local/
│   │   └── ApertureDatabase.kt     # Room entities (LibraryItemEntity, WatchProgressEntity, ProviderEntity, RecentSearchEntity) & DAOs
│   ├── preferences/
│   │   └── UserPreferencesRepository.kt  # DataStore preferences (theme, quality, speed, subtitles)
│   ├── remote/
│   │   ├── MediaApiConfig.kt       # Centralized endpoint paths, host mirror pool, TabId & SubjectType enums
│   │   ├── MediaHttpClient.kt      # Async OkHttp client, mirror failover, Bearer token bootstrap/refresh, TTL cache
│   │   └── model/
│   │       └── MediaRemoteModels.kt # @Serializable DTOs for home, search, detail, play, captions, suggest
│   ├── provider/
│   │   └── PlaybackProvider.kt     # Modular PlaybackProvider interface, BuiltInMediaProvider, CustomJsonProvider, PlaybackProviderManager
│   └── repository/
│       ├── MediaRepository.kt      # Maps remote DTOs to domain models (Home, Movies, TV, Anime, Search, Details)
│       └── LibraryRepository.kt    # Watchlist, Favorites, Watch History, Continue Watching, Recent Searches
├── domain/
│   └── model/
│       └── MediaDomainModels.kt    # UI/domain models: MediaItem, HomeFeed, MediaDetail, StreamSource, SubtitleTrack, etc.
└── ui/
    ├── theme/
    │   └── ApertureTheme.kt        # Pure black color scheme, typography, shapes
    ├── components/
    │   └── ApertureComponents.kt   # GlassPanel, AperturePosterCard, ContinueWatchingCard, MediaHorizontalRow, SkeletonHomeFeed, ErrorStateView
    ├── navigation/
    │   ├── ApertureNavigation.kt   # NavHost + floating glass bottom NavigationBar (7 top-level routes + details + player)
    │   └── PlaybackSessionHolder.kt # Holds active PlaybackLaunchPayload across navigation to PlayerScreen
    └── screens/
        ├── startup/StartupViewModel.kt
        ├── home/HomeScreen.kt & HomeViewModel.kt
        ├── search/SearchScreen.kt & SearchViewModel.kt
        ├── details/DetailsScreen.kt & DetailsViewModel.kt
        ├── player/PlayerScreen.kt & PlayerViewModel.kt
        ├── library/LibraryScreen.kt & LibraryViewModel.kt
        └── settings/SettingsScreen.kt & SettingsViewModel.kt
```

---

## 3. Key Architectural Rules (Do Not Break)

1. **Always pass `detailPath` (slug) alongside `subjectId`**:
   - Detail and playback endpoints require `detailPath` (`slug`).
   - `MediaItem`, `LibraryItemEntity`, `WatchProgressEntity`, and `PlaybackLaunchPayload` all store `detailPath`.
   - Navigation uses `details/{subjectId}?slug={slug}&title={title}` via `navigateToDetails(...)` in `ApertureNavigation.kt`.
2. **Prevent Compose LazyList Duplicate-Key Crashes**:
   - Never use raw `item.id` alone as a `LazyRow`/`LazyColumn`/`LazyVerticalGrid` key if upstream sections can overlap.
   - Always use `itemsIndexed(..., key = { idx, item -> "${idx}_${item.id}" })` and `.distinctBy { it.id }` in repositories.
3. **Keep Playback Providers Independent of Metadata**:
   - `MediaRepository` handles metadata/discovery/search.
   - `PlaybackProviderManager` resolves streams and subtitles across all enabled providers independently; a failing provider must return `ProviderResolutionResult(..., error = ...)` rather than throwing.
   - `StreamSource.headers` (including `Referer` and `User-Agent`) are applied to `OkHttpDataSource.Factory` in `PlayerScreen.kt`.
4. **Database Migrations**:
   - `ApertureDatabase` is at `version = 2` with `fallbackToDestructiveMigration(true)`. Increment `version` whenever modifying any `@Entity`.
5. **Crash & Diagnostic Logging**:
   - `AppLogger` writes to `filesDir/logs/aperture.log` and rotates at `2 MB` (`4 MB` total across `aperture.log` + `aperture.log.1`).
   - Log errors in repositories/clients with `appLogger.e(tag, msg, throwable)` so users can inspect/copy logs from **Settings → Diagnostics & Logs**.

---

## 4. CI/CD (`.github/workflows/build.yml`)

- Triggers on `push` to `main`/`master` and `workflow_dispatch`.
- Decodes `KEYSTORE_BASE64` and builds the signed R8 release APK via `./gradlew assembleRelease` using `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` secrets, then uploads `aperture-release-apk`.
