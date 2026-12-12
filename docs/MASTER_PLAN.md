# NOVA 3D - MASTER PLAN (har naye session mein SAB SE PEHLE ye file parho)

## 1. Maqsad
NOVA 3D ko Blender + Prisma 3D jaisa personal app banana, jisme AI scene-by-scene
animated series (Solo Leveling / Black Clover / JJK style, original story) banaye.
Sirf personal use. AI offline chale; online sirf user se pooch kar.

## 2. Jo possible NAHI (honest list - bar bar try nahi karna)
- Ek instruction se poora episode/movie: NAHI. Scene by scene hi.
- Phone par offline powerful AI: NAHI. Offline = chhota model, simple commands.
- AI ka khud-ba-khud code badalna (bina manzoori): NAHI. AI suggest kare, user manzoor kare.
- Poora Blender phone par: NAHI. Sirf zaruri subset.
- Characters ka khud-ba-khud same look: abhi mushkil. Ready 3D models import karne hain.

## 3. Jo possible hai (is par kaam)
- Har NOVA tool ek "command" (add_object, set_material, move, add_keyframe, set_camera, render_shot, export).
- AI text brief ko commands ki list mein badle; app chalaye; user approve/undo kare.
- AI provider alag layer (Gemini pehle, baad mein badal sakte hain, offline option).
- Zarurat par AI user se poochhe (kaunsa tool/asset/online chahiye).

## 4. Process list (status: [x] ho gaya, [ ] baaki)
Legend: [x] = code likha + JVM par compile/test hua. UI/Android wiring alag likha hai.
### Stage 1 - App theek karna
- [x] Code review, Gradle wrapper, icon, splash, dark theme, manifest, release config
- [x] kotlinOptions -> compilerOptions (Kotlin 2.2)
- [x] CI + release workflow, docs
- [ ] GitHub Actions par build + tests pass (user result bataye)
- [ ] Phone par asli test (crash, speed)
### Stage 2 - Command system (AI ki buniyad)  [package director/]
- [x] Command data model + validation (14 commands)
- [x] SceneEngine: atomic batch, undo/redo (27 tests pass, mutation-checked)
- [ ] Adapter: SceneState <-> app ke asli scene (MainActivity)
- [ ] Studio ke buttons ko commands se chalana
- [ ] MainActivity.kt ko chhoti files mein torna
### Stage 3 - AI Director
- [x] AiProvider interface + PromptBuilder
- [x] OfflineRuleProvider (simple English commands)
- [x] GeminiProvider (REST, model fallback; live API par test NAHI hua)
- [x] Brief -> validated commands (PlanParser)
- [x] Agent loop: plan -> apply -> observe(text) -> fix, max rounds
- [x] UserGate: online se pehle ijazat, AI sawal pooche
- [ ] Dialog UI (ijazat, sawal), API key settings screen
- [ ] Approval/preview screen (Apply / Undo)
- [ ] Screenshot se visual check (agent ko scene dikhana)
- [ ] Chhote badlav khud test karke apply; bare badlav par user se pooche (self-upgrade)
### Stage 4 - Scene ko video banana
- [x] Shot timeline + video settings validation (ExportPlanner)
- [ ] MediaCodec/MediaMuxer encoder (Android)
- [ ] Voice + music jodna
- [ ] Characters: ready GLB import + rig
### Stage 5 - Series pipeline
- [x] Series/Episode/Scene/Shot model + JSON save/load
- [x] ScriptSplitter (script -> scenes/shots), AI project memory text
- [ ] Series UI (script paste, scene list, shot by shot generate)
- [ ] Final edit/export

## 5. Smooth chalne ka system (hang/ruk na jaye)
1. EK TASK = EK CHHOTA KAAM (ek feature ya 1-2 files). Bare rewrite nahi.
2. Har task ke baad: build/test (GitHub Actions), phir is file mein [x] lagao.
3. Task fail ho to: pehle error parho, sirf wahi fix, naya kaam shuru nahi.
4. Har kaam ke baad checkpoint: zip/git commit. Bigarne par wapas ja sako.
5. Bare kaam ko phases mein baanto; har phase ka natija user ko dikhao.
6. User se sirf in surat mein pucho: (a) online/paid cheez, (b) design ka faisla,
   (c) data delete hona ho. Baqi cheezein khud karo aur bata do.
7. Kisi cheez par 2 koshish se hal na ho to ruk kar saaf batao ke kya atka hai.
8. AI-generated code hamesha test ke saath. Bina test ke merge nahi.
9. Self-upgrade: AI proposal likhe -> user manzoor kare -> naya build.
10. Naya session: pehle ye file, phir sirf agla [ ] task.

## 6. Agla qadam
Stage 1 ka build result -> phir Stage 2: command data model.
