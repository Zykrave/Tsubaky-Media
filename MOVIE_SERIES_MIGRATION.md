# Tsubaky Movie & Series (CloudStream) Migration Guide

This workspace contains the cloned `mbtfelix/Tsubaky-Movie` repository prepared for conversion into a **CloudStream-based Movies & Series app**.

## Kept intact (per request)
- All **Material 3 themes**, color palettes, card styles, layouts, drawables, and placeholder assets (`app/src/main/res/`, `ani/dantotsu/themes/`).
- The **mpv / Vulkan player** (`ani/dantotsu/media/anime/player/`, `native/libmpv-vulkan/`).
- The **subtitle services** (OpenSubtitles, SubSource, Stremio, Wyzie).
- The **CloudStream `.cs3` plugin runtime** (`ani/dantotsu/cloudstream/` + `com.github.recloudstream.cloudstream:library-android:4.9.1`).

## Phase 1 completed
- Removed **Readium Kotlin Toolkit** dependencies from `app/build.gradle.kts` and `gradle/libs.versions.toml`.
- Removed **ML Kit OCR** dependencies and deleted `app/src/google/java/ani/dantotsu/media/manga/mangareader/ocr/`.
- Deleted `NovelReaderActivity.kt`, removed its `AndroidManifest.xml` entry, and replaced its launch sites in `CommentsFragment.kt` and `NovelReadFragment.kt`.
- Deleted `app/src/main/java/ani/dantotsu/media/mangaupdates/` and removed its hooks from `MediaDetailsViewModel.kt` and `MediaInfoFragment.kt`.
- Disabled **AnimeThemes** UI entry points (`themes = false` in `MediaDetailsActivity.kt`, hidden Settings > Themes button in `SettingsDialogFragment.kt`, removed the AnimeThemes section from `PlayerScreen.kt`). The `animethemes/` package itself is left in place because `PlayerActivity.kt` still has ~104 `themeMode` references — remove it safely in Android Studio with Gradle compile checks.

## Phase 2 completed
- Expanded `app/src/main/java/ani/dantotsu/others/TmdbService.kt` with full Movie & TV Series discovery and details models/methods:
  - `getTrending()`, `getPopularMovies()`, `getTopRatedMovies()`, `getNowPlayingMovies()`, `getUpcomingMovies()`
  - `getPopularSeries()`, `getTopRatedSeries()`, `getOnTheAirSeries()`
  - `searchMulti(query)`
  - `getMovieDetails(tmdbId)` & `getSeriesDetails(tmdbId)` (seasons, cast, genres, runtime, IMDb ID, poster & backdrop URLs)
- Added `app/src/main/java/ani/dantotsu/cloudstream/CloudstreamCatalog.kt` as a Movie & Series facade over installed Cloudstream `MainAPI` providers (`movieAndSeriesProviders()`, `search()`, `loadDetails()`).
- Added `CloudstreamExtensionManager.movieAndSeriesProviders()` helper.

## Phase 3 checklist (do in Android Studio with Gradle)
1. **Sync & Build**: Run `./gradlew :app:assembleGoogleDebug` in Android Studio to verify everything compiles cleanly.
2. **Swap Home / Search / Details UI** to use `TmdbService` (movies & series rows + details + seasons) and `CloudstreamCatalog` (source search & playback into the existing `PlayerActivity` / `mpv` player), reusing the existing card styles and themes.
3. **Remove remaining legacy packages** with Gradle verifying each step:
   - `animethemes/` (after removing the `themeMode` branches from `PlayerActivity.kt`, `AnimePlayerService.kt`, `BackupRestore.kt`, `MainActivity.kt`)
   - `media/manga/`, `download/manga/`, `media/novel/`, `download/novel/`, `parsers/novel/`
   - Unused Aniyomi/Tachiyomi extension classes under `eu/kanade/` and `tachiyomi/` (keep `SAnime` / `SEpisode` / `Video` if still referenced by `AnimeParser` / `CloudstreamAnimeParser`, or replace them with a tiny model).
4. **Decouple AniList / MAL** login & tracking once TMDB + CloudStream Home/Details are wired up.
