# AI Director engine (package `com.nova3d.mobile.director`)

Status: logic complete and unit-tested on the JVM (27 tests). NOT yet connected to the Studio UI.

## Flow
```
brief text -> DirectorAgent -> AiProvider.plan() -> raw JSON
           -> PlanParser (validate every command) -> SceneEngine.applyAll (atomic)
           -> scene summary text back to the AI -> next round / done
```
- Invalid command or failing batch => nothing is applied; the error goes back to the AI as feedback.
- `ask_user` => `UserGate.answer()`; no answer => status NEEDS_USER.
- Online provider => `UserGate.allowOnline()` first; denied => offline fallback (simple English commands).

## Using it (Kotlin, call off the main thread)
```kotlin
val engine = SceneEngine()
val agent = DirectorAgent(engine, GeminiProvider(apiKey), OfflineRuleProvider(), gate)
val result = agent.run("a hero stands in an alley at night", series.contextForAi())
```
`gate` is your implementation of `UserGate` (dialogs). Store the Gemini key in private app storage, never in Git.
Models are tried in order (`GeminiProvider.DEFAULT_MODELS`); model ids change often, so keep them configurable.

## Honest limits
- GeminiProvider was only tested with a fake HTTP layer, not against the live API.
- The agent "sees" the scene as text. Screenshot feedback is a later step.
- Video encoding (MediaCodec), voice and character import are still to do (Stage 4).

## Next wiring steps
1. Adapter between `SceneState` and the app's real scene objects.
2. Dialogs for `UserGate`, API key screen, approval/preview screen.
