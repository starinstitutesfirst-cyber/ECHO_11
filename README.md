# ECHO Android app — 11.8

Native Android application using Kotlin and Jetpack Compose.

## Build in GitHub Actions

The workflow at `.github/workflows/android.yml` installs JDK 17, Android SDK Platform 35 and Build Tools 35.0.0, then builds with Gradle 8.11.1. The project uses Android Gradle Plugin 8.9.2.

Push the project root (the folder containing `settings.gradle.kts`) to `main`, or run the workflow manually from GitHub Actions. The debug APK is uploaded as `ECHO-debug-apk`.

## Topic navigation correction

Discover's vertical reading queue is rebuilt from the currently selected topic whenever the story collection or selected topic changes. Current-story lookup also checks the selected topic. Cache deduplication is category-aware, so an identical headline associated with separate topics cannot collapse the topic-specific entries.

## Local build requirements

JDK 17, Android SDK Platform 35, Android Build Tools 35.0.0, and Gradle 8.11.1.


Source import trigger updated.
