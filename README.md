# NOVA 3D

NOVA 3D is a native Android 3D creation and animation studio.

## Implemented foundation
- Native Kotlin + Jetpack Compose Android application (no WebView wrapper).
- SceneView + Google Filament native rendering integration.
- Procedural GLTF starter scene embedded in app assets.
- Orbit / zoom / pan camera gestures provided by the 3D viewport.
- Android document picker for importing GLB / glTF assets.
- GitHub Actions workflow configured to build a debug APK.

## Product roadmap
- Object selection and transform gizmos (move / rotate / scale).
- Scene hierarchy and project save/load.
- Character rigging, animation timeline, keyframes and motion tools.
- Materials, lighting, camera presets and render/export pipeline.
- AI Director with free-first model selection; cloud/paid providers remain opt-in.

## Current verification
- Source files and embedded GLTF JSON/binary lengths have been checked.
- Android CI build has not yet been observed or verified; do not treat the APK as release-ready until the workflow completes successfully.

## Build
The project uses Kotlin, Jetpack Compose, Android Gradle Plugin 8.9.1, JDK 17, and SceneView 4.18.0. GitHub Actions runs `gradle assembleDebug` on pushes and pull requests.
