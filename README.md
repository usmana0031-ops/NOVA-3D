# NOVA 3D

NOVA 3D is a native Android 3D scene editor built with Kotlin, Jetpack Compose and SceneView/Filament. It is not a WebView wrapper.

## Implemented editor foundation

- Native Android app and Filament-backed 3D viewport.
- Camera orbit, pan and pinch zoom, with Home/Front/Back/Left/Right/Top/Isometric presets and per-project saved camera eye position.
- Embedded GLTF starter scene and Android document-picker import for GLB/glTF.
- NOVA scene primitives: cube, sphere, cylinder and cone.
- Object selection, multi-selection, rename, duplicate, delete, group and ungroup.
- Per-object visibility controls in the scene hierarchy.
- Object and whole-model move, rotate and scale controls, axis gizmos and grid snapping.
- Per-object material colour, metallic and roughness controls.
- Warm point-light toggle and intensity control.
- Multi-project local library, scene snapshots and debounced auto-save.
- Session Undo/Redo history (up to 40 steps).
- Portable NOVA project JSON import/export, including animation keyframes.\n- Wavefront OBJ mesh export for visible NOVA-created cube, sphere, cylinder and cone primitives, including their world transforms.
- 30 FPS, 120-frame (4-second) transform keyframe timeline for NOVA-created primitives, with linear interpolation, play, pause, stop, clear and project persistence.
- GitHub Actions debug APK build and artifact upload.

## Animation limitations

The current timeline animates transforms of NOVA-created primitive objects. It does not yet animate internal nodes in imported GLB/glTF models, skeletal rigs, blend shapes, cameras or lights. It is a starter keyframe system, not a full professional nonlinear animation editor.

## Project file format and asset portability

A `.nova3d.json` file contains project name, scene transforms, primitive data, lighting settings and animation keyframes. Imported GLB/glTF files are selected from Android storage and referenced by a device content URI; the source model file itself is **not embedded** in the project JSON. When moving a project to another device, copy the original model separately and import it again.

## Remaining development

- Accurate camera-space axis projection and drag math for all gizmos.
- Editable hierarchy and transforms inside imported GLB/glTF files.
- Texture maps, UV controls, PBR material slots and material/asset browser.
- Multiple lights, environment maps, shadows and render-quality controls.
- Animation tracks, imported-rig support and timeline scrubbing polish.
- Imported GLB/GLTF internal-node editing and export are not yet implemented. OBJ export currently includes NOVA-created primitives only; imported models and material textures are excluded.\n- Native GLB/GLTF scene export and video rendering pipeline.
- AI Director provider integration or an on-device AI model; no live AI service is currently connected.
- Automated unit/UI/instrumentation coverage and physical-device QA across supported Android devices.

## Build and verification

- Android Gradle Plugin 8.9.1, Kotlin 2.2.0, JDK 17, Gradle 8.11.1.
- `gradle assembleDebug` runs through `.github/workflows/android.yml` on pushes, pull requests and manual dispatch.
- A successful CI build verifies compilation and APK packaging only. It does not prove runtime behavior, rendering quality or physical-device compatibility.
