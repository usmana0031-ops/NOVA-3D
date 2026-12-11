# NOVA 3D

NOVA 3D is a native Android 3D creation and animation studio.

## Product direction
- Native Kotlin + Jetpack Compose Android application (no WebView wrapper).
- Offline-first project workflow.
- 3D scene viewport and object manipulation.
- Character rigging, animation timeline, keyframes, and asset import.
- AI Director designed with free-first model selection; cloud/paid providers remain opt-in.
- Export pipeline for rendered animation and video.

## Current status
This repository is being initialized. The first milestone establishes the native Android app shell and CI build. The 3D rendering engine, editing tools, AI integrations, and export pipeline are separate implementation milestones and are not yet complete.

## Build
GitHub Actions builds the debug APK on pushes and pull requests. The app uses Android Gradle Plugin, Kotlin, and Jetpack Compose.
