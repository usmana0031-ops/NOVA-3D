# Changelog

## 0.7.0 (unreleased)
- New `director` package (pure Kotlin): command registry, atomic SceneEngine with undo/redo, plan parser,
  offline + Gemini providers, agent loop with user gate, series/episode model, script splitter, export planner.
- 27 new unit tests. INTERNET permission added for the optional online AI (always asked first).
- Not wired into the UI yet.

## 0.6.1
- Gradle wrapper (gradlew, gradle/wrapper) added.
- Branding: adaptive launcher icon (+ themed monochrome), splash screen (Android 12+), dark NOVA theme, app name resource.
- Manifest: OpenGL ES 3.0 requirement, no activity restart on rotation, soft-keyboard resize.
- Build: Kotlin `kotlinOptions` replaced by `compilerOptions` (needed for Kotlin 2.2), release build type with R8 + optional signing.
- CI: uses wrapper, uploads test reports on failure; manual Release APK workflow.
- Docs: MASTER_PLAN, ARCHITECTURE, GITHUB_SETUP.

## 0.6.0
- Previous feature set (see README).
