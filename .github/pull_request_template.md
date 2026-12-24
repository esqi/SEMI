## Summary
<!-- Briefly describe what changed and why. -->

**Related Ticket:** `SEMI-XX` <!-- Replace or remove if not applicable. Do not paste private internal URLs. -->

---

## Affected Modules
- [ ] `:androidApp`
- [ ] `:composeApp`
- [ ] `:core:model`
- [ ] `:core:domain`
- [ ] `:core:data-firebase`
- [ ] `:core:ui`
- [ ] `:feature:household`
- [ ] `:feature:inventory`
- [ ] `:feature:recipes`
- [ ] `:feature:shopping`
- [ ] `build-logic/`
- [ ] `iosApp/`
- [ ] `firestore.rules` / `firestore.indexes.json` / `firebase.json`
- [ ] `docs/` / `docs/kb/` / `llms.txt`

---

## Verification
- [ ] `./gradlew testAndroidHostTest :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64`
- [ ] If `firestore.rules` changed: `npx -y firebase-tools@latest deploy --only firestore:rules --dry-run --non-interactive`
- [ ] Manual emulator / device check (if UI or Firebase flows changed)

**Test / Manual Notes:**
<!-- Add relevant test counts, screenshots, or emulator notes. -->

---

## SEMI Guardrails Checklist
- [ ] **Firebase Spark-only:** No Blaze-only services added without explicit approval (Storage, Cloud Functions, App Hosting). Photos stay compressed `<= 150 KB` in `photoBlobs` behind `:core:domain` `PhotoStorage`.
- [ ] **Public repo hygiene:** No `.firebaserc`, `google-services.json`, `GoogleService-Info.plist`, `.env*`, `local.properties`, personal Firebase IDs, or private internal URLs committed.
- [ ] **Module boundaries:** `:feature:*` modules remain decoupled from `:core:data-firebase`, and `:feature:finance` remains decoupled from `:feature:inventory`.
- [ ] **Docs & Knowledge Base:** Updated `docs/design-doc.md`, `docs/knowledge-base.md`, and `docs/kb/` (`manifest.json`, `module-map.md`, `gotchas.md`) if architecture, dependencies, commands, or pitfalls changed.
- [ ] **Gotchas reviewed:** Checked relevant `KB-001`–`KB-010` rules (e.g., native `Blob`, `CancellationException` rethrow, platform Koin bootstrap, `collectAsStateWithLifecycle()`).
