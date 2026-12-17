# Aperture

Aperture is an all-in-one Android entertainment platform for discovering, organizing, and watching movies, TV shows, and anime directly inside the application.

## Features

- **Material 3 Black-First Design**: Pure `#000000` and `#0A0A0A` surfaces with subtle translucent glass panels and hairline borders.
- **Discovery & Browse**: Dedicated sections for Home, Movies, TV Shows, and Anime with featured hero banners and horizontal poster collections.
- **Search & Filtering**: Instant search with category filters, genre filters, sorting, pagination, and recent/trending searches.
- **Media Details**: Rich metadata, cast & crew, seasons & episodes, watchlist, and favorites.
- **Built-in Native Player**: Media3 ExoPlayer with HLS/DASH/MP4 support, quality switching, subtitle & audio track selection, playback speed, and vertical brightness/volume gestures.
- **Modular Playback Providers**: Enable, disable, add, and remove external playback providers independently of metadata.
- **Personal Library**: Persistent Watchlist, Favorites, Continue Watching, and Watch History backed by Room and DataStore.

## Building

Debug APK:
```bash
./gradlew assembleDebug
```

Signed Release APK (requires `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`):
```bash
./gradlew assembleRelease
```
