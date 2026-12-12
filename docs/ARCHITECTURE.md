# NOVA 3D - Architecture (file map)

Ye map file names aur README se bana hai. Stage 2 mein command system ke saath update hoga.

| File | Kaam |
|---|---|
| MainActivity.kt | App entry, navigation, Studio / Projects / Assets / Director screens, project save/load, OBJ/GLB export |
| AdvancedStudio.kt | UV/texture studio, rigging, IK, offline CPU renderer |
| MeshWorkbench.kt, NovaMeshLabPanel.kt | Mesh Lab (polygon modelling) |
| MeshLabProject.kt, MeshLabGlbExporter.kt | Mesh Lab save/export |
| NovaGlb*.kt | GLB: merge, render, rig, texture, UV |
| NovaRigPoseEvaluator.kt | Rig pose evaluation |
| CameraAnimation.kt | Camera keyframes |

Data: project state SharedPreferences mein JSON (nova3d_project). Models content URI se link hote hain.
Tests: app/src/test (75 unit tests). CI: .github/workflows.

## director/ (new, pure Kotlin, no Android classes except HttpURLConnection/org.json)
| File | Kaam |
|---|---|
| SceneState.kt | Scene model + text summary for the AI |
| Commands.kt | 14 commands, validation, prompt text |
| SceneEngine.kt | Apply commands (atomic), undo/redo |
| Plan.kt | AI reply -> validated commands |
| Providers.kt | AiProvider, OfflineRuleProvider, GeminiProvider |
| Agent.kt | DirectorAgent loop + UserGate |
| Series.kt | Series/Episode/Shot model, JSON, ScriptSplitter, ExportPlanner |

## Planned (wiring)
```
UI  ->  CommandExecutor  ->  scene / tools
          ^
          |  JSON commands (validated)
      AiProvider (Gemini | offline | other)
```
- Har tool ek command (name + params). Undo/redo har command ke saath.
- AiProvider interface alag, taake provider badal sako.
- MainActivity.kt ko chhoti files mein torna.
