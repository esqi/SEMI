---
name: semi-release-pr
description: >-
  Runs SEMI's pre-PR verification, independent subagent code review, public-repo
  hygiene check, linear-history PR merge to main, and automatic/manual Android
  release distribution via Firebase App Distribution. Use when finishing a SEMI
  feature or fix, opening or amending a PR, merging to main, or distributing a build.
---

# SEMI PR & Release Distribution Runbook

## 1. Local Verification
Run with ARM64 JDK 21 (avoid legacy x86 JDKs on Apple Silicon):
```bash
export JAVA_HOME="/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
./gradlew testAndroidHostTest :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64
```
If iOS/plist or KB files changed:
```bash
plutil -lint iosApp/iosApp.xcodeproj/project.pbxproj iosApp/iosApp/Info.plist
python3 -m json.tool docs/kb/manifest.json > /dev/null
```

## 2. Independent Subagent Code Review (Before Pushing/Amending)
Delegate a read-only `research` subagent to review `git diff main` and any untracked files for:
- Firebase Spark-plan compliance and zero-PII telemetry (no emails, passwords, names, invite codes, or home names).
- Debug cold-start safety (default-off Analytics/Crashlytics collection in manifest/plist).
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
- Wait for `CI/android-and-common-tests` to succeed using a scheduled timer (never poll in a shell loop). Note: `ios-compile` is intentionally skipped on PRs.
- Once green:
```bash
gh pr merge <PR_NUMBER> --rebase --delete-branch
git checkout main && git pull --ff-only origin main
```

## 6. Android Release Distribution (Automatic on `main`)
Code pushes/merges to `main` automatically run `distribute-android.yml` (skipping docs/agent/markdown-only commits), executing `./gradlew testAndroidHostTest` before uploading the `release` APK to `internal-testers` with the commit subject as release notes.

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
