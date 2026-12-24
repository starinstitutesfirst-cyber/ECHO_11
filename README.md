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
