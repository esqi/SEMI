---
description: Core architectural guardrails, Firebase Spark constraints, and public-repo hygiene for SEMI.
---

# SEMI Project Rules

## 1. Firebase Spark Plan Constraints
- Target the **free Firebase Spark plan** (Auth, Cloud Firestore, classic Hosting, Analytics, Crashlytics, and App Distribution). Do **not** introduce Blaze-only services (Firebase Storage, Cloud Functions, App Hosting) unless explicitly approved.
- Keep companion watch apps (`:wearApp`, `SEMIWatch`) Spark-free and Zero-PII via phone-relayed sync (Wear OS Data Layer / `WatchConnectivity`) rather than standalone watch auth.
- **iOS & watchOS Free Apple ID Only (Direct Xcode Install):** Assume a paid Apple Developer Program Team ID will **never** exist; iOS and watchOS builds are installed directly via Xcode only. Do **not** add or require App Store Connect distribution, Sign in with Apple, App Groups (`group.*`), APNs / Push Notifications, or HTTPS iOS Universal Links (`apple-app-site-association` / `applinks:` Associated Domains). Keep Apple targets using only free-Apple-ID capabilities (`Email/Password` auth, custom `semi://join/{code}` URL scheme, `UserDefaults.standard`, `AppIntents`, and `WatchConnectivity`).
- Store Phase 1 photos (receipts, barcodes, expiry labels) as compressed `<= 150 KB` JPEG/WebP blobs in `households/{householdId}/photoBlobs/{photoId}` behind a `:core:domain` `PhotoStorage` interface, fetched lazily on tap.
- **Zero-PII Telemetry & Debug Opt-Out:** Never send emails, passwords, display names, invite codes, or household names to Analytics or Crashlytics (attach only opaque IDs such as `uid` and `active_household`). Default collection OFF in `AndroidManifest.xml` and `Info.plist` so debug builds never emit before `FirebaseInitializer.configureIfNeeded()` runs eagerly on startup.

## 2. Public Repository Hygiene
- **Never commit** `.firebaserc`, `.firebase/`, `google-services.json`, `GoogleService-Info.plist`, `.env*`, `local.properties`, `.agents/rules/local-anchors.md`, `iosApp/iosApp.xcodeproj/project.xcworkspace/`, personal Apple `DEVELOPMENT_TEAM` IDs in `project.pbxproj`, personal Firebase project IDs, Firebase App IDs, or private Atlassian (`*.atlassian.net`) URLs.
- Keep `.firebaserc.example` as the committed template.

## 3. Security Rules & Architecture Boundaries
- Always delegate `firestore.rules` edits to `firestore-rules-author` and validate with `npx -y firebase-tools@latest deploy --only firestore:rules --dry-run --non-interactive`.
- Follow the phased MVP scope in `docs/design-doc.md` (`:core:model`, `:core:domain`, `:core:data-firebase`, `:feature:*`) and keep `:feature:finance` decoupled from `:feature:inventory`.
- Validate string caps by **UTF-8 bytes** (matching Firestore `string.size()`), chunk bulk `WriteBatch`es (`<= 450` ops), delete replaced/removed `photoBlobs` atomically inside the `WriteBatch` (with `NonCancellable` rollback in ViewModels), and use edge-to-edge `WindowInsets` (`consumeWindowInsets` before `imePadding`, `safeDrawing` for cutouts).
- **Koin DI Safety:** Never use `viewModelOf`/`singleOf`/`factoryOf` on constructors with non-DI default parameters (e.g., lambdas or primitives); use explicit `viewModel { ... }` / `single { ... }` factories and cover every feature Koin module with a `koinApplication` resolution test in `commonTest`.
- **Watch, Glance & R8 Safety:** Keep `:wearApp`'s `applicationId` (`id.aktiadi.semi`) and `ANDROID_KEYSTORE_*` release signing identical to `:androidApp`; use flat `@Serializable` DTOs (with `schemaVersion`, `<= 16 KiB` command / `<= 60 KiB` ACK & context caps, and bumped `updatedAtEpochMillis` on rollbacks); mask Glance `itemId`s non-negative (`hash and Long.MAX_VALUE`); keep explicit `{ <init>(); }` R8 rules for transitive `RoomDatabase` / `InputMerger` and `WearableListenerService` subclasses.

## 4. Machine-Readable Knowledge Base
- Start from `llms.txt` and `docs/kb/manifest.json` (`docs/kb/module-map.md`, `docs/kb/gotchas.md`) before modifying Gradle config, Firebase code, or module boundaries.
- Update `docs/kb/manifest.json`, `docs/kb/module-map.md`, and `docs/knowledge-base.md` whenever dependencies, Firebase services, or module boundaries change.

## 5. Git, Review & CI Workflow
- The default branch is **`main`**. Maintain a linear git history: squash PR commits, use **Rebase and merge** (`gh pr merge --rebase --delete-branch`), never create merge commits, and pull with `--ff-only` or `--rebase`.
- Run an **independent subagent code review** over `git diff main` (plus untracked files) and fix High/Medium findings **before** opening or amending/force-pushing a PR.
- Keep `GIT_DEFAULT_HASH: sha256` in GitHub Actions workflows (SHA-256 repo), keep `ios-compile` gated to `push` on `main` / `workflow_dispatch`, and keep `distribute-android.yml` auto-distributing on code `push` to `main` (skipping docs/agent-only paths, independent of `ios-compile`). Pass dynamic values to `run:` via `env:` (no raw `${{ }}` interpolation) and use randomized `GITHUB_OUTPUT` delimiters.

## 6. Jira Ticket & Multi-Surface Documentation Process
- **Ticket first (every task):** Before implementing any new feature, fix, or refactor, create a Jira ticket (`SEMI-XX`) using the project and site configured in git-ignored `.agents/rules/local-anchors.md`. Record the full **Specs** and **Implementation Plan** in the ticket description and transition it to `In Progress` (always discover transitions first rather than guessing IDs).
- **Reference cleanly:** Reference `SEMI-XX` in the commit message and PR description. Never commit private Atlassian URLs or Confluence page IDs into tracked repository files.
- **Document all places:** Update every applicable repo doc (`docs/design-doc.md`, `docs/ideas.md`, `docs/knowledge-base.md`, `docs/kb/manifest.json`, `docs/kb/module-map.md`, `docs/kb/gotchas.md`, `llms.txt`) and sync the private Confluence pages listed in `.agents/rules/local-anchors.md` (Design Doc, Shared Idea Board, Engineering KB & Runbook).
- **Close the loop on merge:** After the PR is rebase-merged to `main`, post the **Walkthrough** (summary, verification counts, live deploys, follow-ups) on the Jira ticket, attach the GitHub PR remote link, and transition the ticket to `Done`.
