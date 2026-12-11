# NOVA 3D

NOVA 3D is a native Android 3D creation and animation studio.

## Implemented foundation
- Native Kotlin + Jetpack Compose Android application (no WebView wrapper).
- SceneView + Google Filament native rendering integration.
- Procedural GLTF starter scene embedded in app assets.
- Orbit / zoom / pan camera gestures provided by the 3D viewport.
- Whole-model move (X/Y/Z), rotate (X/Y/Z), and uniform-scale controls.
- Reset transform controls and local single-scene save/restore using Android app storage.
- Android document picker for importing GLB / glTF assets.
- GitHub Actions workflow configured to build a debug APK.

## Product roadmap
- Per-object selection, scene hierarchy, and multi-project save/load.
- On-screen transform gizmos and object-level editing.
- Character rigging, animation timeline, keyframes and motion tools.
- Materials, lighting, camera presets and render/export pipeline.
- AI Director with free-first model selection; cloud/paid providers remain opt-in.

## Current verification
- Source files and embedded GLTF JSON/binary lengths have been checked.
- Baseline debug APK build completed successfully (workflow run #9).
- Transform-control and local-save changes are committed; their CI build is pending verification.
- Device installation, runtime, and imported-model compatibility still require physical-device testing.

## Build
The project uses Kotlin, Jetpack Compose, Android Gradle Plugin 8.9.1, JDK 17, and SceneView 4.18.0. GitHub Actions runs `gradle assembleDebug` on pushes and pull requests.
