# AGENT.md — Aperture Project Guide

This document describes the architecture, file layout, data flow, Firebase integration, and build conventions for **Aperture** (Android Media Platform) so future contributors and AI agents can make safe, consistent changes.

---

## 1. Tech Stack & Build Configuration

- **Language & UI**: Kotlin, Jetpack Compose, Material 3 (black-first `#000000` / `#0A0A0A` / charcoal surfaces with translucent glass panels)
- **DI**: Hilt (`@HiltAndroidApp`, `@AndroidEntryPoint`, `@HiltViewModel`)
- **Networking**: OkHttp + `kotlinx.serialization`
- **Local Persistence**: Room (`ApertureDatabase`, version `4`, `MIGRATION_2_3`, `MIGRATION_3_4` with per-profile isolation) + DataStore Preferences (`UserPreferencesRepository`)
- **Cloud Auth & Sync (Optional)**: Firebase BoM `34.0.0`, Firebase Auth (`Google Sign-In` via Jetpack Credential Manager `GetSignInWithGoogleOption`), Cloud Firestore (named database via `R.string.firestore_database_id` in `app/src/main/res/values/firebase_applet_config.xml`)
- **Media Playback & Downloads**: AndroidX Media3 (`ExoPlayer`, HLS, DASH, `DefaultDataSource` + `OkHttpDataSource`), playable PiP with `RemoteAction`s, Android `DownloadManager` saving to public `Downloads/Aperture/<Title>/`
- **Image Loading**: Coil (`ApertureApp` implements `ImageLoaderFactory`)
- **Min/Compile/Target SDK**: `26` / `35` / `35` (`app/build.gradle.kts`)
- **Application ID / Namespace**: `com.aperture.app` (no `.debug` suffix on debug builds so SHA-1 and `google-services.json` match)
- **R8 & Signing**:
  - `android.enableR8.fullMode=true` in `gradle.properties`
  - `isMinifyEnabled = true`, `isShrinkResources = true` for `release` in `app/build.gradle.kts`
  - Keep rules in `app/proguard-rules.pro` cover `kotlinx.serialization`, `com.aperture.app.data.cloud.**`, `@Keep`, `@DocumentId`/`@ServerTimestamp`, `androidx.credentials.**`, and `com.google.android.libraries.identity.googleid.**`
  - Release signing reads `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`

---

## 2. Project Structure (`app/src/main/java/com/aperture/app/`)

```text
com.aperture.app/
├── ApertureApp.kt                       # Application class: Coil ImageLoader + AppLogger crash handler
├── MainActivity.kt                      # Single-activity Compose host + SplashScreen + AccountSession wiring
├── di/
│   └── AppModule.kt                     # Hilt singletons: Json, OkHttpClient, Room DB v3, DAOs, FirebaseAuth, named FirebaseFirestore
├── data/
│   ├── cloud/
│   │   ├── AccountRepository.kt         # Optional Google Sign-In, multi-profile CRUD (max 6), per-profile Firestore sync
│   │   ├── AvatarImageHelper.kt         # Zero-permission Photo Picker JPEG compression (160x160 base64 data URI) & safe decoding
│   │   ├── CloudModels.kt               # @Keep Firestore models: UserAccount, WatchProfile, CloudLibraryItem, CloudWatchProgress
│   │   └── FirestoreErrorHandler.kt     # Structured JSON logging for Firestore errors
│   ├── download/
│   │   └── MediaDownloadManager.kt      # DownloadManager wrapper, public Downloads/Aperture/ paths, in-app playback payload builder
│   ├── local/
│   │   └── ApertureDatabase.kt          # Room v3 entities (LibraryItem, WatchProgress, Provider, RecentSearch, Download) & DAOs
│   ├── logging/
│   │   └── AppLogger.kt                 # 4 MB rotating file logger + global UncaughtExceptionHandler
│   ├── preferences/
│   │   └── UserPreferencesRepository.kt # DataStore preferences (quality, audio, speed, aspect, seek, PiP, gestures, subtitles, NSFW)
│   ├── provider/
│   │   └── PlaybackProvider.kt          # Modular PlaybackProvider interface, BuiltInMediaProvider, CustomJsonProvider, PlaybackProviderManager
│   ├── remote/
│   │   ├── MediaApiConfig.kt            # Centralized endpoint paths, host mirror pool, TabId & SubjectType enums
│   │   ├── MediaHttpClient.kt           # Async OkHttp client, mirror failover, Bearer token bootstrap/refresh, TTL cache
│   │   ├── NuxtWebPageExtractor.kt      # Fallback webpage metadata/stream extractor
│   │   └── model/
│   │       └── MediaRemoteModels.kt     # @Serializable DTOs for home, search, detail, play, captions, suggest
│   └── repository/
│       ├── MediaRepository.kt           # Maps remote DTOs to domain models (deduplicated cast, NSFW checks, fallback helpers)
│       └── LibraryRepository.kt         # Watchlist, Favorites, History, Continue Watching, Recent Searches, cloud sync read/upsert helpers
├── domain/
│   └── model/
│       ├── ContentSafetyFilter.kt       # Strict NSFW/18+ filtering for discovery, posters, details, and playback
│       ├── EpisodeQueryParser.kt        # Season/episode query parsing helpers
│       ├── LocalGenreCatalog.kt         # Curated local genre catalog
│       ├── MediaDomainModels.kt         # Domain models: MediaItem, HomeFeed, MediaDetail, StreamSource, SubtitleTrack, UserPreferences
│       └── PlaybackPreferenceResolver.kt# Quality, audio, and subtitle preference matching
└── ui/
    ├── theme/
    │   └── ApertureTheme.kt             # Pure black color scheme, typography, shapes
    ├── components/
    │   ├── ApertureComponents.kt        # GlassPanel, AperturePosterCard (NSFW-guarded), ContinueWatchingCard, MediaHorizontalRow
    │   └── ProfileAvatar.kt             # Reusable circular avatar (base64 data URI, HTTPS URL, or colored initial fallback)
    ├── navigation/
    │   ├── ApertureNavigation.kt        # NavHost + floating glass bottom bar (shows active profile avatar on Settings tab when signed in)
    │   ├── AppLifecycleCoordinator.kt   # Tracks foreground/reopen transitions
    │   └── PlaybackSessionHolder.kt     # Holds active PlaybackLaunchPayload across navigation to PlayerScreen
    └── screens/
        ├── startup/StartupViewModel.kt
        ├── home/HomeScreen.kt & HomeViewModel.kt
        ├── search/SearchScreen.kt & SearchViewModel.kt
        ├── details/DetailsScreen.kt, DetailsViewModel.kt & DownloadOptionsSheet.kt
        ├── player/PlayerScreen.kt, PlayerViewModel.kt, PlayerSheets.kt, PlayerUiComponents.kt & SubtitleParser.kt
        ├── library/LibraryScreen.kt & LibraryViewModel.kt   # Includes Watchlist, Favorites, History, and Downloads (in-app & external play)
        └── settings/AccountSection.kt, SettingsScreen.kt & SettingsViewModel.kt
```

---

## 3. Key Architectural Rules (Do Not Break)

1. **Always pass `detailPath` (slug) alongside `subjectId`**:
   - Detail and playback endpoints require `detailPath` (`slug`).
   - If metadata lookup fails for a poster on Home, `DetailsScreen` redirects via `onFallbackToSearch` so the user lands directly on Search with that title query.
2. **Prevent Compose LazyList Duplicate-Key Crashes & Duplicate Cast**:
   - Always use `itemsIndexed(..., key = { idx, item -> "${idx}_${item.id}" })` and `.distinctBy { it.id }` in repositories.
   - Deduplicate cast/crew entries by normalized name so each person appears once.
3. **Keep Playback Providers Independent of Metadata & Support Offline Files**:
   - `PlaybackProviderManager` resolves streams and subtitles independently of `MediaRepository`.
   - `PlayerScreen` uses `DefaultDataSource.Factory(context, okHttpDataSourceFactory)` so both remote HTTP streams and local `content://`/`file://` downloads play inside the app.
   - `PlayerViewModel` supports reading local subtitle files alongside remote captions.
4. **Strict Content Safety (NSFW / 18+)**:
   - When `allowNsfwContent` is `false`, `ContentSafetyFilter` must prevent adult entries from displaying posters (`AperturePosterCard` checks `LocalAllowNsfw`), appearing in lists/search, or starting playback.
5. **Playable PiP & Gestures**:
   - Picture-in-Picture registers play/pause and seek `RemoteAction`s so users can control playback while minimized.
   - Vertical volume/brightness swipes and press-and-hold-for-2x speed are user-toggleable from Settings (`UserPreferencesRepository`).
6. **Optional Firebase Auth & Firestore Rules**:
   - **Never block the app behind login.** Home, Search, Saved, Downloads, and Player must stay fully usable when signed out.
   - Always obtain Firestore via `FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))`.
   - Never attach Firestore snapshot listeners or execute queries when `auth.currentUser?.uid` is null or blank.
   - Only use Google Sign-In via Credential Manager (`GetSignInWithGoogleOption`); never call `signInAnonymously()` or `signInWithEmailAndPassword()`.
   - When updating existing Firestore documents (`users/{uid}`, `profiles/{profileId}`, `library/{subjectId}`, `progress/{progressId}`), use partial `.update(...)` without overwriting immutable `userId`, `profileId`, or `createdAt` fields.
   - Encode profile pictures using `AvatarImageHelper` (zero-permission `PickVisualMedia`, `160x160` JPEG base64 `NO_WRAP` data URI under `110_000` chars).
   - Keep `firestore.rules`, `firebase-blueprint.json`, and `firestore.test.js` in sync whenever changing cloud schemas.
7. **Database Migrations**:
   - `ApertureDatabase` is at `version = 3` with `MIGRATION_2_3` for the `downloads` table. Increment `version` and add a migration whenever modifying any `@Entity`.
8. **Crash & Diagnostic Logging**:
   - `AppLogger` writes to `filesDir/logs/aperture.log` (4 MB total across `aperture.log` + `aperture.log.1`). Log errors with `appLogger.e(tag, msg, throwable)` for inspection from **Settings → Diagnostics**.

---

## 4. CI/CD (`.github/workflows/build.yml`)

- Triggers on `push` to `main`/`master` and `workflow_dispatch`.
- Restores `app/google-services.json` from `secrets.GOOGLE_SERVICES_JSON_BASE64` or `secrets.GOOGLE_SERVICES_JSON` if the file is not present in the repository (failing cleanly with instructions if neither exists).
- Decodes `KEYSTORE_BASE64` and builds the signed R8 release APK via `./gradlew assembleRelease` using `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`, then uploads `aperture-release-apk`.
- Make sure the **release keystore SHA-1 and SHA-256** fingerprints are added to Firebase Console (`aperture-app-login`) so Google Sign-In works in signed release builds as well as debug builds.
