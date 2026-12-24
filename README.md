# ECHO Android app — 11.8

Native Android application using Kotlin and Jetpack Compose.

This repository starts from the ECHO 11.8 Fresh Topic Isolation source archive. The GitHub Actions workflow builds the debug APK on pushes and pull requests.

## Build

The workflow installs JDK 17, Android SDK Platform 35, Build Tools 35.0.0, and Gradle 8.11.1, then runs `clean assembleDebug`. The APK is uploaded as the `ECHO-debug-apk` artifact.

## Current focus

- Keep the Discover reading queue isolated to the selected topic.
- Rebuild the queue when topic selection or story collection changes.
- Keep cached story identity topic-aware.
- Require publication timestamps within the last 48 hours.
- Filter broad Transport feeds for explicit mobility relevance.

Build status must be confirmed in GitHub Actions; repository upload alone is not evidence of successful compilation.
