<p align="center"><img src="docs/branding/banner.png" alt="NOVA 3D" width="100%"></p>

# NOVA 3D

Native Android 3D scene editor (Kotlin, Jetpack Compose, SceneView/Filament). Personal project, v0.6.1.
AI Director engine: [docs/DIRECTOR_ENGINE.md](docs/DIRECTOR_ENGINE.md) (logic done, UI wiring pending)
Roadmap: [docs/MASTER_PLAN.md](docs/MASTER_PLAN.md) | Build on GitHub: [docs/GITHUB_SETUP.md](docs/GITHUB_SETUP.md) | Structure: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)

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
- Portable NOVA project JSON import/export, including primitive and camera animation keyframes.
- Wavefront OBJ mesh export for visible NOVA-created cube, sphere, cylinder and cone primitives, including their world transforms.
- Native GLB 2.0 export for visible NOVA-created primitives, with baked world transforms, triangle normals and per-object PBR base-colour/metallic/roughness materials.
- Imported binary GLB full-scene export: preserves the imported node hierarchy, applies saved imported-node TRS edits, and appends NOVA-created visible primitives without flattening the imported scene.
- Imported GLB hierarchy editing: node visibility, translation, Euler rotation and per-axis scale controls, with saved node edits.
- 30 FPS, 120-frame (4-second) transform keyframe timeline for NOVA-created primitives, with linear interpolation, play, pause, stop, clear, clickable frame markers, per-frame key deletion and project persistence.
- GitHub Actions unit-test, debug APK build and artifact upload workflow.

## UV and texture studio

- Editable normalized UV atlas points and face layout, with JSON export.
- Offline procedural checker texture generation and PNG export.
- Imported binary GLB UV editing for TEXCOORD_0 accessors using FLOAT/VEC2 data, with U/V scale and offset controls.
- UV-edited GLB export.
- Generated checker PNG embedding into imported GLB as a glTF image, sampler, texture and PBR material; the generated material is assigned to each mesh primitive.
- UV editing validates accessor types, byte strides and buffer-view bounds. Sparse UV accessors and non-FLOAT UV formats are not supported.

## Advanced rigging and skeletal animation

- Editable NOVA humanoid bone hierarchy, local bone pose controls, vertex skin weights and two-bone IK solver.
- Rig JSON import/export with hierarchy and weight validation; exported weights are normalized.
- Imported binary GLB skin binding writes glTF JOINTS_0, WEIGHTS_0, skin joint nodes and inverse-bind matrices.
- Bone rotation keyframe timeline with frame scrubbing, pose application, linear interpolation and 30 FPS glTF animation export.
- Rig binding currently requires one root bone, one embedded GLB binary buffer, FLOAT POSITION accessors and mesh primitives sharing one vertex count. Imported meshes with different vertex counts, sparse attributes or external .gltf buffers are rejected with an explanatory error.
- The exported GLB contains skin and rotation animation data. The rig editor includes a 2D hierarchical bone-pose preview with parent-child rotation accumulation and 30 FPS Play/Pause/Stop timeline playback. “Preview rig animation in Filament” loads the rig-bound animated GLB into the main viewport and auto-plays its exported glTF animation through Filament; the existing imported-animation controls can pause/stop the clip. “Preview baked frame in Filament” loads a static selected-frame GLB. Both previews use a temporary cache file and leave the project's saved source model URI and .nova3d.json snapshot unchanged; “Restore source model” returns to the original model.

## Offline rendering

- CPU still renderer with depth-tested triangle rasterization, directional lighting, exposure and ambient-light controls.
- Renders NOVA-created primitives and imported GLB triangle meshes.
- Imported GLB rendering reads FLOAT/VEC3 POSITION accessors, optional UBYTE/USHORT/UINT indices, parent-child node transforms, and glTF linear-blend skinning from JOINTS_0/WEIGHTS_0 with inverse-bind matrices.
- Skin attributes support VEC4 UBYTE/USHORT/FLOAT data in the embedded GLB buffer; malformed counts, references, sparse skin attributes and unsupported formats are rejected.
- Render output is exported as PNG. Skinned pose deformation is evaluated from the joint node transforms present in the imported GLB; this offline still renderer does not yet play the NOVA rig editor timeline against the imported mesh.
- Imported render currently supports TRIANGLES primitives, base-colour factors and embedded glTF base-colour images with FLOAT/VEC2 TEXCOORD_0 sampling. Texture wrapping is clamped in the offline rasterizer. Morph targets, non-triangle primitive modes, normal/metallic-roughness texture maps and physically based environment lighting are not yet included.

## Mesh Lab

- Polygon mesh data model with vertex/face topology validation.
- Face extrusion and inset replace the source polygon with side walls and a cap, avoiding the internal overlapping face that previously made the result non-manifold.
- Face fan subdivision, selected-face triangulation, face-normal flipping, Laplacian smoothing, OBJ import/export (including slash-form and negative face indices) and a 20-step operation undo stack.
- Axis-based mesh reflection (X/Y/Z) with face-winding correction and merge-by-distance cleanup for coincident vertices.
- Automated unit tests verify closed-edge manifold topology after cube-face extrusion, inset, triangulation and normal flipping, alongside OBJ import/export, duplicate-vertex remapping, cube validity, subdivision and smoothing.
- OBJ saving is exposed through Android's document picker.
- Current limitation: Mesh Lab remains a separate modelling workbench; it is not yet wired into the Filament viewport or imported GLB node graph. Face selection is stepped through Previous/Next controls rather than selected directly in a 3D mesh viewport.

## Director and asset-library scope

The Director currently maps a short text brief to a small set of procedural primitive layouts (city, room, nature, product and abstract). It runs offline and does not call a cloud AI provider or generate detailed meshes. The Asset Library currently manages the imported GLB/glTF model link for the active project and documents built-in primitives; it is not yet a multi-asset catalogue.

## Project file format and asset portability

A .nova3d.json file contains project name, scene transforms, primitive data, lighting settings and animation keyframes. Imported GLB/glTF files are selected from Android storage and referenced by a device content URI; the source model file itself is not embedded in the project JSON. When moving a project to another device, copy the original model separately and import it again.

## Build and verification

- Android Gradle Plugin 8.9.1, Kotlin 2.2.0, JDK 17, Gradle 8.11.1.
- gradle testDebugUnitTest runs unit tests before gradle assembleDebug in .github/workflows/android.yml.
- Successful CI verifies the automated tests, compilation and APK packaging. It does not replace physical-device QA, runtime testing of user-supplied GLB files or visual quality review.
