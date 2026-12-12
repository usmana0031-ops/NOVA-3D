# Prompt for ChatGPT (copy everything inside the box)

```
I attached NOVA-3D-complete.zip, an Android (Kotlin, Gradle) project. Please put it on my GitHub as a PRIVATE repository named "NOVA-3D" and start the build.

Rules:
1. Do NOT change, reformat or "improve" any source or Gradle file. Upload exactly what is in the zip.
2. Unzip it. The zip has one top folder, NOVA-3D-main. The repository ROOT must contain that folder's contents directly (gradlew, build.gradle.kts, app/, docs/, .github/, .gitignore, .gitattributes at the root, not nested inside another folder).
3. Before pushing, list the root files and confirm these exist: gradlew, gradle/wrapper/gradle-wrapper.jar, gradle/wrapper/gradle-wrapper.properties, app/build.gradle.kts, app/src/main/AndroidManifest.xml, app/src/main/res/, app/src/main/java/com/nova3d/mobile/director/, app/src/test/, .github/workflows/android.yml, .github/workflows/release.yml, docs/MASTER_PLAN.md. Dot-folders (.github) are often dropped by upload tools, so verify they are really in the repo.
4. Keep gradlew executable (git update-index --chmod=+x gradlew). Use branch "main".
5. Use only your official GitHub connection / OAuth. NEVER ask me to paste a token, password or key into this chat. If you cannot push directly, say so clearly, then give me exact step-by-step instructions for the GitHub website (Add file > Upload files) and the Termux commands from docs/GITHUB_SETUP.md.
6. Add no secrets and no extra files. Commit message: "NOVA 3D 0.7.0 initial import".
7. After the push, open the Actions tab, run the workflow "Android Build" (workflow_dispatch), wait for it, and report: the run URL, whether it is green, and for a red run the exact failing step and the last 40 log lines. Do not try to fix code by guessing; just report.
8. Finish with a short checklist of what you did and what you could not do.
```

Note: ChatGPT may not be able to push at all (it depends on your plan and the GitHub connector). Then use docs/GITHUB_SETUP.md yourself.
