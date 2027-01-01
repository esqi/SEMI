---
name: semi-release-pr
description: >-
  Runs SEMI's pre-PR verification, independent subagent code review, public-repo
  hygiene check, linear-history PR merge to main, and automatic/manual Android
  release distribution via Firebase App Distribution. Use when finishing a SEMI
  feature or fix, opening or amending a PR, merging to main, or distributing a build.
---

# SEMI PR & Release Distribution Runbook

## 0. Jira Ticket & Planning (Standard Process)
- Before writing code, create a Jira ticket (`SEMI-XX`) in the project/site from git-ignored `.agents/rules/local-anchors.md` containing the **Specs** and **Implementation Plan**.
- Discover available transitions (never hardcode IDs) and transition `SEMI-XX` to `In Progress`.
- Reference `SEMI-XX` in the commit subject/body and PR description (never commit private Atlassian URLs or Confluence page IDs).

## 1. Local Verification
Run with ARM64 JDK 25 (avoid legacy x86 JDKs on Apple Silicon):
```bash
export JAVA_HOME="/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew -Pkotlin.incremental=false detekt testAndroidHostTest koverXmlReport koverHtmlReport koverVerify :androidApp:assembleDebug :wearApp:assembleDebug :wearApp:testDebugUnitTest :composeApp:compileKotlinIosSimulatorArm64
```
If `:wearApp` changed, also verify release R8 packaging: `./gradlew :wearApp:assembleRelease`.
If `firestore.rules` or `rules-tests/` changed (prepend JDK 25 to `PATH` so `firebase-tools` does not pick legacy JDK 16):
```bash
npx -y firebase-tools@latest deploy --only firestore:rules --dry-run --non-interactive
npx -y firebase-tools@latest emulators:exec --only firestore "npm --prefix rules-tests test"
```
If iOS/watchOS/plist or KB files changed:
```bash
plutil -lint iosApp/iosApp.xcodeproj/project.pbxproj iosApp/iosApp/Info.plist iosApp/SEMIWatch/Info.plist
git diff main -- iosApp/iosApp.xcodeproj/project.pbxproj | grep -qE '^\+.*DEVELOPMENT_TEAM[[:space:]]*=[[:space:]]*"?[A-Z0-9]{10}' && exit 1 || true
xcodebuild -project iosApp/iosApp.xcodeproj -scheme SEMIWatch -destination 'generic/platform=watchOS Simulator' CODE_SIGNING_ALLOWED=NO build
python3 -m json.tool docs/kb/manifest.json > /dev/null
```
*(Never pass `-sdk iphonesimulator` when building `iosApp` with an embedded watchOS target — `-sdk` overrides `SDKROOT` for all targets; use `-destination` instead.)*

## 2. Independent Subagent Code Review (Before Pushing/Amending)
Delegate a read-only `research` subagent to review `git diff main` and any untracked files for:
- Firebase Spark-plan compliance and zero-PII telemetry (no emails, passwords, names, invite codes, or home names).
- Debug cold-start safety (default-off Analytics/Crashlytics collection in manifest/plist).
- Koin DI safety (verify `viewModelOf`/`singleOf`/`factoryOf` bindings resolve only registered types — no unregistered default lambdas/primitives — and every feature module has a `koinApplication` resolution test).
- Edge-to-edge `WindowInsets` (no double top/bottom padding, `consumeWindowInsets(innerPadding)` before `imePadding()`, `safeDrawing` cutout safety).
- Camera & sheet state (`rememberSaveable` across Activity recreation, temp-file cleanup on cancel/error, off-Main image encoding/decoding).
- Firestore data safety (chunked `WriteBatch` `<= 450` ops, atomic `photoBlobs` deletion + `NonCancellable` ViewModel rollback, UTF-8 byte-length validation, negative-delta guard on `WASTE`/`COOK`).
- Global Firestore collections (Spark plan): bounded `.limit(...)` queries, single-flight `Mutex` on initial cache fetch, `runTransaction` for concurrent append-only writes, server-enforced `request.time` timestamps in `firestore.rules`, and committing local household writes *before* mutating non-deletable global catalogs.
- KMP / iOS text & slug safety: never use Java-only Unicode script regexes (`\p{IsHan}` — use explicit Unicode char ranges instead) and never collapse non-ASCII custom slugs onto a shared fallback like `"item"` (use a deterministic hash such as FNV-1a hex).
- GitHub Actions hardening (`env:` instead of raw `${{ }}` in `run:`, randomized `GITHUB_OUTPUT` delimiters, `GIT_DEFAULT_HASH: sha256`).
- Companion Watch, Glance & R8 safety: matching `:wearApp` `applicationId` + release signing, flat Swift-Codable DTOs with `decodeIfPresent` defaults, `<= 16 KiB` command / `<= 60 KiB` ACK & `updateApplicationContext` caps, `isWatchAppInstalled` + `DispatchQueue.main.async` on `WCSessionDelegate`, `CancellationException` rethrow, bumped rollback timestamps, non-negative Glance `itemId`, and R8 `{ <init>(); }` keeps for `RoomDatabase`/`InputMerger`/`WearableListenerService`.
- Security rules, KMP boundaries, error handling, tests, and public-repo hygiene.

Fix all valid High and Medium findings, then re-run Step 1.

## 3. Public Repo Hygiene Check
Confirm secret files remain ignored and no private IDs or Atlassian URLs are tracked (replace placeholders with the project's local anchors):
```bash
git check-ignore -v .firebaserc androidApp/google-services.json iosApp/iosApp/GoogleService-Info.plist .env local.properties .agents/rules/local-anchors.md
git ls-files -zco --exclude-standard | xargs -0 grep -nE '<personal-firebase-project-id>|<personal-app-id>|your-org\.atlassian\.net' || echo "CLEAN"
```

## 4. Linear Commit & PR Against `main`
- Squash changes on the feature branch into a clean single commit (never add merge commits).
- Push with `git push -u origin <branch>` (or `git push --force-with-lease` when amending an existing PR).
- Open or update the PR against `main` following `.github/pull_request_template.md`.

## 5. Wait for CI & Rebase-Merge
- Wait for `CI/android-and-common-tests` and `CI/firestore-rules-tests` to succeed using a scheduled timer (never poll in a shell loop). (iOS/watchOS builds are verified locally on macOS only — no macOS GitHub Actions job.)
- Once green:
```bash
gh pr merge <PR_NUMBER> --rebase --delete-branch
git checkout main && git pull --ff-only origin main
```
- Post the **Walkthrough** comment (`TWG_AGENT_DEFAULTS=1 twg jira workitem comment create --issue-id SEMI-XX --body-format markdown`), attach the GitHub PR remote link (`twg jira workitem link pr --id SEMI-XX --target <PR_URL> --resolved`), discover transitions before transitioning `SEMI-XX` to `Done` (never hardcode/guess transition IDs), and sync the Confluence pages listed in `.agents/rules/local-anchors.md` (`twg confluence content body-formats html` -> `content get --format html` with `--draft` for `page` / published for `live_doc` -> assert `html.count(target) == 1` before patching -> `content update --format html --snapshot-token <token> --ack-body-formats --yes`, omitting `--draft` on `live_doc`).

## 6. Android Release Distribution (Automatic on `main`)
Code pushes/merges to `main` automatically run `distribute-android.yml` (skipping docs/agent/markdown-only commits), executing `./gradlew testAndroidHostTest` before uploading the `release` APK to `internal-testers` with the commit subject as release notes.
Verify the auto-triggered run on `main` via `gh run list --workflow="distribute-android.yml" --limit 2` and `gh run view <RUN_ID>`.

To trigger a manual override (e.g., `debug` build, `aab`, or custom tester groups/notes):
```bash
gh workflow run distribute-android.yml --ref main \
  -f build_variant=release \
  -f artifact_format=apk \
  -f tester_groups=internal-testers \
  -f release_notes="<concise release notes>"
```
Check completion with `gh run view <RUN_ID>` after a timer and verify both:
1. The GitHub Actions Artifact (`semi-android-<variant>-<format>-*`, retained 30 days).
2. Successful Firebase App Distribution upload to `internal-testers`.
