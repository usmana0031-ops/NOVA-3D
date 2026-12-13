# NOVA 3D — Phase 1: Core Studio Completion

Base: `main` at `a699dc27524d90fe5e0e0333f53da99dd4556987`
Working branch: `phase-1-core-studio`

## Rule
Phase 1 must reach 100% against the acceptance criteria below before Phase 2 begins. Existing working features must be preserved. Every implementation task must have tests, a successful Android CI build, and a documented limitation where physical-device verification is still required. Do not mark a feature complete from source presence alone.

## Verified baseline from current main source and README

- [x] Native Android / Compose / SceneView-Filament app foundation exists.
- [x] Primitive scene objects, selection, transforms, materials, hierarchy actions and camera presets are documented.
- [x] Project library and JSON import/export exist; project data is persisted locally.
- [x] Basic primitive transform keyframe timeline and playback exist.
- [x] OBJ / GLB primitive export and imported GLB hierarchy editing are documented.
- [x] Offline still-image renderer and separate Mesh Lab workbench exist.
- [x] GitHub Actions run #295 completed successfully for the current main commit; this is CI evidence, not device QA.
- [x] Director/Series screens exist in source; they are not Phase 1 completion criteria.

## Known gaps / limitations requiring Phase 1 work or explicit verification

- [ ] Mesh Lab remains a separate workbench with no shared live face-selection/node graph in the main Filament viewport. A direct 'Send edited mesh to Studio' handoff now exports GLB bytes, stores them in the active project and navigates to Studio; the pure handoff-state contract now has regression tests; end-to-end viewport load, persistence and device verification remain open.
- [ ] Mesh Lab already supports tap-to-select against projected 2D face polygons in its own Canvas viewport (with approximate painter-order depth sorting); this is not true 3D ray/triangle picking and is not connected to the main Filament viewport. Polygon hit-test regression tests added.
- [ ] Imported GLB is copied into app-private per-project storage on import; portable `.nova3d` ZIP bundles now embed a single-file GLB and restore it into the imported project's private storage. Automated codec tests are added; CI/device verification remains pending. Legacy `.nova3d.json` imports remain supported. Multi-file JSON glTF dependencies are not yet bundled.
- [ ] JSON glTF files may reference external buffers/textures; they still rely on a persisted document-provider URI until a complete multi-file asset bundle is implemented.
- [ ] Core editor source is heavily concentrated in MainActivity.kt; extract only behind tested, behaviour-preserving boundaries.
- [ ] Complete audit of project switching, save/restore, undo/redo, autosave and imported-model edits for cross-project data leakage. Fixed: undo/redo snapshots include camera keyframes and animation easing; delayed autosaves carry the originating project ID and project name; project upsert preserves unrelated projects and now consolidates pre-existing duplicate entries for the saved project; blank project IDs are rejected. Editor scene preferences use a per-project namespace, and startup restores the active project's snapshot into its namespace. Legacy default-project preferences are migrated on first use. A shared validated scene-state parser and project-open resolver feed both startup hydration and manual project switching; A→B→A regression tests verify each project's transform, model URI and object payload restore independently, while missing/invalid snapshots resolve to clean defaults. Tests also cover malformed/non-finite values, numeric bounds, duplicate project entries and blank IDs. Broader Android SharedPreferences transition tests remain open. The redundant second legacy-preference migration inside `StudioScreen` has been removed; `Nova3DApp` is now the single owner of per-project initialization/migration, while `StudioScreen` only reads the initialized project namespace.
- [x] Fix camera-animation timeline restore on project open/switch; empty/legacy snapshots now clear it safely. Unit tests added for populated, missing and blank payloads.
- [x] Copy imported GLB 2.0 assets into app-private per-project storage; validate the complete GLB container structure (JSON-first chunk order, aligned chunk lengths, bounds and declared total length). Each import now receives a unique per-project filename/URI so SceneView's location-keyed instance can detect a replacement model. Regression tests cover GLB validation and unique asset naming; CI runs #339 and #340 now pass, including unit tests and debug APK build; end-to-end device verification remains open.
- [ ] Verify camera, selection, gizmos, object transforms, material editing and viewport gestures on Android 12 hardware. This cannot be established by CI alone.
- [ ] Verify invalid/corrupt GLB and project-file handling without crashes or silent data loss.
- [ ] Verify export output by reopening generated OBJ/GLB and project files in an independent compatible viewer.
- [ ] Add/extend automated regression tests for all fixes and critical state transitions. GLB validation, portable bundle codec and project-library isolation tests have been added; CI runs #337 and #338 passed for duplicate-project consolidation and blank-ID rejection. Mesh Lab strict index parsing and serializer limits are implemented; projected face-picking tests are added. A shared project-scene restore parser and its regression tests are committed. New unique-GLB-URI behavior and its regression test passed CI runs #339 and #340. Mesh Lab handoff helper/tests passed CI runs #341–#343. A shared project-open resolver and A→B→A state-isolation tests have now been added; CI runs #344, #345 and #346 passed. A follow-up cleanup removed duplicate legacy-preference migration from `StudioScreen`; its CI verification is pending.

## Phase 1 acceptance gate

Phase 1 is 100% only when:
1. Every item in the known-gap list is fixed or explicitly demonstrated as not applicable with a documented reason and test evidence.
2. Core scene editing and project persistence pass automated regression tests.
3. Android debug build and unit tests pass in GitHub Actions on the final Phase 1 commit.
4. No existing working feature is knowingly regressed.
5. Physical-device checks are reported honestly; CI success must not be described as device QA.

## Work order

1. Audit project-state ownership and project-switch/save/restore paths; add regression tests before changing behaviour. (In progress: camera-animation restore defect fixed; project-scoped state, validated restore parsing, autosave ownership and duplicate-ID consolidation are covered; Android SharedPreferences transition and broader A/B switching tests remain.)
2. Close project portability gap for imported GLB assets without breaking existing project JSON compatibility. (Implemented for single-file GLB bundles and unique per-import storage URIs; verify latest CI, end-to-end Mesh Lab handoff and cross-device round trip; multi-file glTF remains open.)
3. Define and implement a tested integration boundary between Mesh Lab mesh data and the main Studio scene/viewport; do not fake direct face picking if the renderer API cannot support it.
4. Improve core editor module boundaries in small, tested extractions only after state ownership is understood.
5. Run complete CI and record device verification status.

## Progress

- Audit and acceptance criteria: complete.
- Implementation: camera-animation restore fix; durable local GLB copy and full container validation; portable ZIP bundle codec with embedded GLB, legacy JSON import compatibility, and app-private asset restoration. Automated tests cover GLB structure and bundle round trips.
- Phase 1 completion: progress percentage not recalculated in this update; the previous 26% figure is stale and must not be treated as current. Implemented work includes single-file GLB portability, camera timeline undo/redo, project-ID-safe autosave, per-project editor preference namespaces with legacy default-project migration, delayed autosave project-name ownership, strict Mesh Lab face-index parsing, serializer/parser face-size parity, projected face-picking regression tests, a shared validated scene-restore parser, and duplicate/blank project-ID autosave safeguards. CI runs #337 and #338 passed for the autosave duplicate/blank-ID safeguards, and #339 and #340 passed unit tests plus debug APK build for unique GLB asset URIs. The Mesh Lab-to-Studio handoff contract is now extracted and unit-tested; its Android viewport/persistence path still requires runtime verification. Multi-file glTF and broader editor/state audit remain open.


### Portable bundle hardening follow-up

- Enforce the 8 MiB manifest limit during export as well as import, and the 512 MiB embedded GLB limit during packing.
- Enforce an overall bundle-size ceiling before unpacking.
- Remove stale `model_asset` references when exporting without an embedded model; reject unsupported asset paths during import.
- Added regression tests for stale asset references, unsupported paths, and oversized manifests. CI verification is pending.


### CI regression correction

- The first new bundle regression run exposed a test/implementation mismatch: export sanitization removed an unsupported `model_asset` value before validation, so the invalid-path test did not observe rejection.
- Export now validates any pre-existing `model_asset` value before sanitizing device-specific fields. Export and import both enforce the overall bundle-size ceiling.
- Re-run verification is tracked by GitHub Actions run #353; do not treat the earlier #350–#352 failures as passing.
