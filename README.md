# Aperture

Aperture is an all-in-one Android entertainment platform for discovering, downloading, organizing, and watching movies, TV shows, and anime directly inside the application.

## Features

- **Material 3 Black-First Design**: Pure `#000000` and `#0A0A0A` surfaces with translucent glass panels and hairline borders.
- **Discovery & Browse**: Home, Movies, TV Shows, and Anime feeds with featured hero banners, horizontal poster collections, and automatic search fallback when poster metadata is unavailable.
- **Search & Filtering**: Instant search with category filters, genre filters, sorting, pagination, and recent/trending searches.
- **Media Details**: Rich metadata, deduplicated cast & crew listings, seasons & episodes, watchlist, favorites, and a dedicated **Download** action right beside **Play Now**.
- **Built-in Native Player**: Media3 ExoPlayer with HLS/DASH/MP4 and local offline file playback, quality/audio/subtitle track selection, customizable seek steps, aspect ratio modes, auto-hide controls, and **keep screen on**.
- **Player Gestures & 2x Speed**: Optional vertical swipe gestures for volume (right side) and brightness (left side), plus **press-and-hold anywhere** for temporary **2x playback speed**.
- **Playable Picture-in-Picture (PiP)**: Floating PiP window with live play/pause and seek controls, plus optional auto-enter PiP when leaving the player.
- **Downloads & Offline Playback**: Download movies, series, and anime with chosen quality, audio, and subtitles directly to public `Downloads/Aperture/<Title>/`. Manage progress in **Saved → Downloads**, **play downloaded videos inside Aperture** (with local subtitle support), or open them in external players.
- **Strict Content Safety (NSFW / 18+)**: Toggle NSFW content in Settings; when disabled, adult titles are filtered from discovery and search, posters are blocked from loading, and playback is prevented.
- **Optional Cloud Account & Multiple Watching Profiles**: Powered by Firebase Auth (Google Sign-In via Jetpack Credential Manager) and Cloud Firestore (`aperture-app-login`). Sign in optionally from the top of Settings to:
  - Create, edit, switch, and delete up to **6 watching profiles** (name, accent color, Kids flag, and custom profile picture via the zero-permission Android Photo Picker).
  - Sync watchlist, favorites, and watch progress per profile via **Sync Now**.
  - Display the active profile picture in place of the **Settings** gear icon in the bottom navigation bar when signed in.
  - Aperture stays 100% functional without signing in.
- **Modular Playback Providers**: Enable, disable, add, and remove external playback providers independently of metadata.
- **Personal Library & Clean Settings**: Persistent Watchlist, Favorites, Continue Watching, Watch History, and Downloads backed by Room v3 and DataStore, plus organized Settings, cache/history controls, rotating diagnostics logs, and developer links.

## Developer

**Ayush Ranjan**
- Telegram: [@ayush9942](https://t.me/ayush9942)
- Updates & Releases: [@Ayuuu_Release](https://t.me/Ayuuu_Release)
- GitHub: [github.com/Ayush9942](https://github.com/Ayush9942)

## Building

### Prerequisites

Firebase builds require `app/google-services.json` (matching package name `com.aperture.app`).

- **Local builds**: Place your `google-services.json` in `app/google-services.json` (and add your debug/release keystore SHA-1 and SHA-256 fingerprints in Firebase Console for Google Sign-In).
- **GitHub Actions CI**: Either commit `app/google-services.json` (private repo) or add it as a repository secret named `GOOGLE_SERVICES_JSON` (raw JSON) or `GOOGLE_SERVICES_JSON_BASE64` (base64-encoded). The workflow automatically restores `app/google-services.json` before running `./gradlew assembleRelease`.

### Commands

Debug APK:
```bash
./gradlew assembleDebug
```

Unit Tests:
```bash
./gradlew :app:testDebugUnitTest
```

Signed Release APK (requires `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`):
```bash
./gradlew assembleRelease
```

## GitHub Actions Secrets (Release Workflow)

| Secret | Purpose |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded release `.jks` keystore |
| `KEYSTORE_PASSWORD` | Release keystore password |
| `KEY_ALIAS` | Signing key alias |
| `KEY_PASSWORD` | Signing key password |
| `GOOGLE_SERVICES_JSON` or `GOOGLE_SERVICES_JSON_BASE64` | Firebase `app/google-services.json` (required if not committed in the repo) |
