# NOVA 3D

NOVA 3D is a native Android 3D scene editor built with Kotlin, Jetpack Compose and SceneView/Filament. It is not a WebView wrapper.

## Working foundation

- Native Android app and Filament-backed 3D viewport.
- Embedded GLTF starter scene and device document-picker import for GLB/glTF.
- Scene objects: add cube/sphere, select, multi-select, rename, duplicate, delete, group and ungroup.
- Object and whole-model move, rotate and scale controls.
- 3-axis viewport gizmos, rotation rings, selection highlighting and optional grid snapping.
- Multi-project local library, per-project scene snapshots and debounced auto-save.
- Session Undo/Redo history (up to 40 steps).
- Portable NOVA project JSON export/import using Android's document picker.
- GitHub Actions debug APK build and artifact upload.

## Project file format and asset portability

A `.nova3d.json` file contains the project name, scene transforms, and NOVA primitive/object data. Imported GLB/glTF files are selected from Android storage and are referenced by a device content URI; the source model file itself is **not embedded** in the project JSON. When moving a project to another device, copy the original model separately and import it again.

## Not yet complete / requires further development

- Accurate camera-space axis projection and drag math for all gizmos (current drag mapping is approximate).
- Dedicated camera controls/presets beyond SceneView's built-in viewport gestures.
- Editable hierarchy inside imported GLB/glTF files; current object hierarchy edits NOVA-created primitives.
- Full material/texture editor, lighting rig controls and asset browser.
- Animation timeline, rigging, keyframes and playback/export.
- Native scene render/export to GLB/GLTF/MP4 and production render settings.
- AI Director provider integration and actual generative 3D workflows.
- Automated UI/instrumentation coverage and physical-device QA across supported Android devices.

## Build and verification

- Android Gradle Plugin 8.9.1, Kotlin 2.2.0, JDK 17, Gradle 8.11.1.
- `gradle assembleDebug` is run by `.github/workflows/android.yml` on pushes, pull requests and manual dispatch.
- A successful CI build verifies compilation and APK packaging only. It does not prove runtime behavior or physical-device compatibility.
