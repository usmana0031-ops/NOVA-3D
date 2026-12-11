# NOVA 3D

NOVA 3D is a native Android 3D scene editor built with Kotlin, Jetpack Compose and SceneView/Filament. It is not a WebView wrapper.

## Implemented editor foundation

- Native Android app and Filament-backed 3D viewport.
- Camera orbit, pan and pinch zoom, with Home/Front/Back/Left/Right/Top/Isometric presets and per-project saved camera eye position.
- Embedded GLTF starter scene and Android document-picker import for GLB/glTF.
- Functional Asset Library screen showing the linked model, re-import and unlink actions, plus built-in primitive capabilities.
- Offline NOVA Director scene generator with prompt presets for city, room/interior, nature, product showcase and abstract scenes; generated primitives are editable in the Studio.
- NOVA scene primitives: cube, sphere, cylinder and cone.
- Object selection, multi-selection, rename, duplicate, delete, group and ungroup.
- Per-object visibility controls in the scene hierarchy.
- Object and whole-model move, rotate and scale controls, axis gizmos and grid snapping.
- Per-object material colour, metallic and roughness controls.
- Configurable three-point studio lighting rig: warm key-light toggle/intensity, cool fill light and violet rim light, with fill/rim preferences persisted locally.
- Multi-project local library, scene snapshots and debounced auto-save.
- Session Undo/Redo history (up to 40 steps).
- Portable NOVA project JSON import/export, including animation keyframes.\n- Wavefront OBJ mesh export for visible NOVA-created cube, sphere, cylinder and cone primitives, including their world transforms.
- Native GLB 2.0 export for visible NOVA-created primitives, with baked world transforms, triangle normals and per-object PBR base-colour/metallic/roughness materials. Imported GLB assets are not merged into this export yet.
- 30 FPS, 120-frame (4-second) transform keyframe timeline for NOVA-created primitives, with linear interpolation, play, pause, stop, clear, clickable frame markers, per-frame key deletion and project persistence.
- GitHub Actions debug APK build and artifact upload.

## Additional offline mesh operations

Mesh Lab also includes axis-based mesh reflection (X/Y/Z) with face-winding correction and merge-by-distance cleanup for coincident vertices. These operations use the same validated mesh history and can be undone. Automated tests cover reflected closed topology, duplicate-vertex remapping, and polygon triangulation.

## Mesh Lab (new offline modelling kernel)

- Polygon mesh data model with vertex/face topology validation.
- Face extrusion and inset replace the source polygon with side walls and a cap, avoiding the internal overlapping face that previously made the result non-manifold.
- Face fan subdivision, selected-face triangulation, face-normal flipping, Laplacian smoothing, OBJ import/export (including slash-form and negative face indices) and a 20-step operation undo stack.
- Automated unit tests verify closed-edge manifold topology after cube-face extrusion, inset, triangulation and normal flipping, alongside OBJ import/export (including negative indices), cube validity, subdivision and smoothing.
- OBJ saving is exposed through Android's document picker.
- Current limitation: Mesh Lab is a separate modelling workbench; it is not yet wired into the Filament viewport or imported GLB node graph. Face selection is currently stepped through Previous/Next controls rather than selected directly in a 3D mesh viewport.

## Director and asset-library scope

The Director currently maps a short text brief to a small set of procedural primitive layouts (city, room, nature, product and abstract). It runs offline and does not call a cloud AI provider or generate detailed meshes. The Asset Library currently manages the single imported GLB/glTF model link for the active project and documents built-in primitives; it is not yet a multi-asset catalogue.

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
- A true generative-AI Director provider or on-device model; the current Director is a deterministic offline procedural scene builder, not an LLM/image-to-3D service.
- Automated unit/UI/instrumentation coverage and physical-device QA across supported Android devices.

## Build and verification

- Android Gradle Plugin 8.9.1, Kotlin 2.2.0, JDK 17, Gradle 8.11.1.
- `gradle assembleDebug` runs through `.github/workflows/android.yml` on pushes, pull requests and manual dispatch.
- A successful CI build verifies compilation and APK packaging only. It does not prove runtime behavior, rendering quality or physical-device compatibility.
