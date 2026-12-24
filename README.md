# ECHO Android app — 11.9

Native Android application using Kotlin and Jetpack Compose.

## Build in GitHub Actions

The workflow at `.github/workflows/android.yml` installs JDK 17, Android SDK Platform 35 and Build Tools 35.0.0, then builds with Gradle 8.11.1. The project uses Android Gradle Plugin 8.9.2.

Push the project root (the folder containing `settings.gradle.kts`) to `main`, or run the workflow manually from GitHub Actions. The debug APK is uploaded as `ECHO-debug-apk`.

## Restored settings features (11.9)

- Topic creation and renaming dialogs are hosted in Settings, where their controls are visible and usable.
- New topics are saved immediately and the refresh receives the updated topic list rather than a stale state snapshot.
- Daily new-story notifications can be enabled in Settings. Android 13+ notification permission is requested when enabled; WorkManager checks connected-network feeds once per 24 hours and notifies only when new stories are found.
- A dark Material 3 color scheme, brighter secondary text, stronger image scrim and explicit form-field colors improve reading contrast.

## Topic navigation correction

Discover's vertical reading queue is rebuilt from the currently selected topic whenever the story collection or selected topic changes. Current-story lookup also checks the selected topic. Cache deduplication is category-aware, so an identical headline associated with separate topics cannot collapse the topic-specific entries.

## Local build requirements

JDK 17, Android SDK Platform 35, Android Build Tools 35.0.0, and Gradle 8.11.1.


Source import trigger updated.

## ECHO 12.0 improvements

### Reading continuity
- The selected topic is persisted across launches.
- Viewed stories are persisted using category-aware story IDs.
- Discover starts with unread stories after a relaunch, rather than rebuilding the queue from the beginning of the cache.
- Existing title-only viewed markers are migrated to category-aware IDs when possible.

### Image delivery
- Publisher image extraction now checks Open Graph, Twitter image metadata, image-source links and article-body image elements.
- Relative image URLs are resolved against the publisher page.
- Successful extraction results are cached for 30 days; failed extraction attempts are negatively cached for 15 minutes.
- A rotating batch of up to eight missing publisher images is enriched per refresh with bounded concurrency.
- Discover sends browser-like image request headers and has distinct loading and failure states. It never substitutes unrelated thumbnails or logos.

### Excel backup
Settings includes **Export Excel backup**. Android's save-document picker lets the user choose the destination folder and filename. The macro-free XLSX workbook contains separate worksheets for All Stories, Saved, History, Topics, Read IDs and App State.

### Editorial interface
Discover uses a redesigned high-contrast editorial card, larger headline hierarchy, image loading/failure treatments, swipe navigation and a fixed four-item bottom navigation bar.
