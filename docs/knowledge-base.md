# SEMI — Engineering Knowledge Base & Runbook

> **Audience:** Contributors & maintainers building SEMI on Android, iOS, and Firebase (Spark Free Plan)  
> **Last Updated:** 2027-01-02  
> **Related:** [System Design & Architecture (`docs/design-doc.md`)](design-doc.md) · [Shared Idea Board (`docs/ideas.md`)](ideas.md)  
> **Machine-Readable Index:** [`llms.txt`](../llms.txt) · [`docs/kb/manifest.json`](kb/manifest.json) · [`docs/kb/module-map.md`](kb/module-map.md) · [`docs/kb/gotchas.md`](kb/gotchas.md)

This document captures the verified toolchain, platform gotchas, Firebase Spark patterns, engineering standards, and everyday commands learned while scaffolding and hardening SEMI.

---

## 1. Local Toolchain & Environment

| Tool | Requirement / Verified Version | Notes |
| :--- | :--- | :--- |
| **JDK** | OpenJDK **25** LTS (ARM64 on Apple Silicon) | Avoid legacy x86 JDKs on Apple Silicon Macs. Ensure `JAVA_HOME` points to JDK 25 (e.g., `/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home`). |
| **Android SDK** | `compileSdk 37.2`, `minSdk 26`, `targetSdk 37` | Compose Multiplatform `1.13.0` requires `compileSdk >= 37.1`; SEMI pins `compileSdk 37.2` and `targetSdk 37` (Android 17) in `gradle/libs.versions.toml`. |
| **Gradle Wrapper** | **9.9.4** | Always invoke `./gradlew`. |
| **Firebase CLI** | `npx -y firebase-tools@16.0.1` | Pinned in CI/CD (`ci.yml`, `distribute-android.yml`); prefer `npx` over a global install. Use `--non-interactive` in scripts/CI. |
| **Xcode (iOS)** | **Xcode 15+** (full app) | Full iOS app signing/running requires Xcode.app. Kotlin/Native compilation (`:composeApp:compileKotlinIosSimulatorArm64`) works with Apple Command Line Tools alone. |

---

## 2. Verified Dependency Stack (Dec 2026)

Managed centrally in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml):

| Component | Version |
| :--- | :--- |
| **Gradle** | `9.9.4` |
| **Android Gradle Plugin (AGP)** | `9.5.3` |
| **Google Services Plugin** | `4.6.0` |
| **Firebase Crashlytics Gradle Plugin** | `3.0.8` |
| **Kotlin** | `2.5.0` |
| **Compose Multiplatform** | `1.13.0` (`material-icons-core` `1.7.3`) |
| **GitLive Firebase KMP** | `3.0.0` (Auth + Firestore + Analytics + Crashlytics) |
| **Koin BOM** | `4.2.2` |
| **JetBrains Navigation Compose** | `2.10.0` |
| **JetBrains Lifecycle** | `2.11.0` |
| **AndroidX Core KTX / Activity Compose / Biometric** | `1.20.0` / `1.13.1` / `1.4.0` |
| **kotlinx-coroutines** | `1.11.0` |
| **kotlinx-serialization-json** | `1.13.0` |
| **kotlinx-datetime** | `0.9.1` |
| **Kotlinx Kover** | `0.9.11` (line-coverage reporting & CI baseline gate) |
| **Detekt** | `2.0.0-alpha.8` (`dev.detekt`, static analysis across KMP modules) |

---

## 3. AGP 9.x & KMP Architecture Gotchas

### 3.1 Split `:androidApp` from `:composeApp`
AGP 9.0+ forbids applying `com.android.application` and `org.jetbrains.kotlin.multiplatform` in the same Gradle module.
- **Solution:** Keep `:androidApp` as a thin Android-only module (`com.android.application`) containing `SemiApplication`, `MainActivity`, manifest, and `google-services.json`, depending on `:composeApp` (`com.android.kotlin.multiplatform.library`).

### 3.2 `compileSdk 37.2` Minor API Syntax
Compose Multiplatform `1.13.0` triggers `checkDebugAarMetadata` failures on `compileSdk < 37.1`. In AGP 9.5+, configure the minor API level with:
```kotlin
compileSdk {
    version = release(37) { minorApiLevel = 2 }
}
```
The values `android-compileSdk = "37"` and `android-compileSdkMinor = "2"` live in `gradle/libs.versions.toml` and are shared by `build-logic/`.

### 3.3 Convention Plugins (`build-logic/`)
All library and feature modules share three convention plugins to prevent Gradle boilerplate drift:
- `semi.kmp.library` — KMP targets (Android library + `iosArm64` / `iosSimulatorArm64`), `commonTest` setup.
- `semi.kmp.compose` — extends `semi.kmp.library` with Compose Multiplatform & compiler plugins.
- `semi.kmp.feature` — extends `semi.kmp.compose` with `:core:model`, `:core:domain`, `:core:ui`, Koin, Navigation, and Lifecycle dependencies.

### 3.4 Koin Initialization Lifecycle
- **Never** call `startKoin { ... }` inside a `@Composable` function — recomposition or activity recreation causes duplicate Koin startup crashes.
- Initialize Koin once in platform entry points:
  - **Android:** `SemiApplication.onCreate()` (`androidApp/src/main/kotlin/id/aktiadi/semi/SemiApplication.kt`), invoking `SemiAndroidBootstrap`.
  - **iOS:** `initSemiIos()` called from `iOSApp.swift` before presenting `MainViewController`.

---

## 4. Firebase Spark Plan & GitLive `3.0.0` Patterns

### 4.1 Spark-Free Architecture (Auth + Firestore + Analytics + Crashlytics)
- SEMI targets the **free Firebase Spark plan**. Do **not** add Blaze-only services (Firebase Storage, Cloud Functions, App Hosting) without explicit approval.
- Firebase Analytics and Crashlytics are free on Spark and wired behind `:core:domain` `AnalyticsTracker` & `ErrorReporter` contracts (`FirebaseTelemetry.kt`), disabled in debug builds (`!FirebaseEnvironment.isDebugBuild`) so debug traffic never pollutes production dashboards.
- **Zero-PII telemetry rule:** Never pass emails, passwords, display names, invite codes, or household names to Analytics or Crashlytics; attach only opaque IDs (`uid`, `active_household`) and coarse context keys.
- Phase 1 photos (receipts, barcodes, expiry labels) are compressed to **`<= 150 KB` JPEG/WebP** (downscaled to `<= 1600 px` on `Dispatchers.Default`, with Android `Bitmap.recycle()` cleanup) and stored in `households/{householdId}/photoBlobs/{photoId}` behind the `:core:domain` `PhotoStorage` interface. Blobs are fetched **lazily on tap**, never inside list listeners.

### 4.2 Persisting Firestore `bytes` via Native `Blob` (GitLive `3.0.0` Gotcha)
Passing a `ByteArray` inside a Kotlin `Map` to GitLive `DocumentReference.set()` serializes it as a Firestore array/list, which fails `firestore.rules` `data.data is bytes`.
- **Solution:** Use the `expect/actual` adapter in `NativePhotoBlobStore`:
  - **Android (`NativePhotoBlobStore.android.kt`):** `docRef.compat.set(payload)` with `com.google.firebase.firestore.Blob.fromBytes(bytes)` and read back with `snapshot.getBlob("data")?.toBytes()`.
  - **iOS (`NativePhotoBlobStore.ios.kt`):** `docRef.compat.setData(payload)` (via `com.google.firebase.serialization.setData`, avoiding the deprecated `set` overload) with `Blob.fromBytes(bytes)` and read back with `snapshot.getBlob("data")?.toBytes()`.
  - Both bridge callbacks with `suspendCancellableCoroutine` and check `cont.isActive` before resuming.

### 4.3 Coroutine Cancellation Safety in `runFirebaseCall`
Always rethrow `CancellationException` before mapping exceptions to `AppError`:
```kotlin
internal suspend fun <T> runFirebaseCall(block: suspend () -> T): AppResult<T> = try {
    AppResult.Success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    AppResult.Failure(e.toAppError())
}
```
Swallowing `CancellationException` breaks structured concurrency when screens or `flatMapLatest` household listeners are cancelled.

### 4.4 Thread-Safe Initialization & Debug Emulator Auto-Connect
`FirebaseInitializer.configureIfNeeded()` guards one-time setup with a `@Volatile` flag + platform `withInitLock { ... }`.
- In debug builds (`FirebaseEnvironment.isDebugBuild`), it automatically attaches:
  - **Auth Emulator:** port `9099`
  - **Firestore Emulator:** port `8080`
  - **Host:** `10.0.2.2` (Android emulator) / `127.0.0.1` (iOS simulator)
- Emulator configuration errors **fail loudly** in debug rather than silently falling back to live production Firestore.

### 4.5 Firestore Security Rules Validation
Always validate `firestore.rules` with a dry-run before deploying:
```bash
npx -y firebase-tools@latest deploy --only firestore:rules --dry-run --non-interactive
```
Security rules enforce `memberIds` isolation, role boundaries (`OWNER` / `MEMBER` / `VIEWER`), `preparedMeals` bounds, and `photoBlobs` immutability + size/MIME limits (`<= 160 KB`, `image/jpeg` or `image/webp`).

---

## 5. iOS SPM & Xcode Notes

- `iosApp/iosApp.xcodeproj/project.pbxproj` uses **Swift Package Manager (SPM)** for `firebase-ios-sdk` (`FirebaseAuth`, `FirebaseFirestore`, `FirebaseAnalytics`, `FirebaseCrashlytics`) targeting **iOS 15.0+**. No CocoaPods required.
- **`ENABLE_USER_SCRIPT_SANDBOXING = NO`** is required in Xcode build settings so the Gradle `embedAndSignAppleFrameworkForXcode` Run Script phase can read/write framework outputs.
- Always open `iosApp/iosApp.xcodeproj` in Xcode on macOS to resolve SPM packages and add your local git-ignored `iosApp/iosApp/GoogleService-Info.plist` (already referenced as a build resource).

---

## 6. Domain & UI Engineering Standards

- **Strict MVI (`:core:ui`):** Every feature screen uses `MviViewModel<State, Intent, Effect>` with `StateFlow<UiState>`, sealed `UiIntent`, pure `Reducer`, and `Channel<UiEffect>`.
- **Lifecycle-aware collection:** Use `collectAsStateWithLifecycle()` in Compose UI instead of `collectAsState()`.
- **Android ActivityResult callbacks:** Capture latest lambdas via `rememberUpdatedState` inside `PhotoBridge.android.kt` so callbacks never invoke stale references after recomposition.
- **Icons & Backup:** Prefer `Icons.AutoMirrored.Filled.List` for RTL readiness; keep `android:allowBackup="false"` in `AndroidManifest.xml` so auth/household data is not unexpectedly restored via cloud backup.
- **Money & Currency (`:core:model`):** Store amounts as `Long` minor units paired with ISO-4217 `CurrencySpec`. Format magnitudes with `ULong` conversion so `Long.MIN_VALUE` never overflows `abs()`.
- **Inventory & Recipe Math (`:core:domain`):**
  - `ComputeFefoDeductionUseCase` converts quantities into the ingredient's base unit and sorts dated batches before undated batches.
  - `CalculateRecipeMatchUseCase` aggregates duplicate ingredient rows in a recipe and flags incompatible `UnitFamily` mismatches instead of silently ignoring them.
  - `PackSizeCalculator` guards against `NaN`, non-positive pack sizes, floating-point epsilon edge cases, and mismatched `baseUnit` values.
  - `FoodSafetyGuidelines` accepts `FRIDGE` and `FREEZER` only (rejects `PANTRY` for cooked leftovers).
  - `NutritionEvaluator` returns nullable `GglBadge?` (`null` when 0 ingredients carry nutrition data) so empty estimates are never falsely displayed as green/safe.

---

## 7. Public Repository Hygiene Checklist

Never commit any of the following files or values:
- `.firebaserc` (commit `.firebaserc.example` instead)
- `androidApp/google-services.json`
- `iosApp/iosApp/GoogleService-Info.plist`
- `local.properties`, `.env*`
- Personal Firebase project IDs, Firebase App IDs, or private Atlassian URLs

Run this check before committing/pushing:
```bash
# 1. Confirm secret files are git-ignored
git check-ignore -v .firebaserc androidApp/google-services.json iosApp/iosApp/GoogleService-Info.plist local.properties

# 2. Confirm no private identifiers appear in non-ignored files (replace patterns with your own values)
git ls-files -co --exclude-standard | xargs grep -nE 'your-private-project-id|your-org\.atlassian\.net' || echo "Clean"
```

---

## 8. Common Commands Runbook

```bash
# Set JDK 25 (Apple Silicon Homebrew example; prepend $JAVA_HOME/bin for firebase-tools@latest)
export JAVA_HOME="/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"

# Run all unit tests + Android debug APK + iOS Kotlin/Native compile check
./gradlew testAndroidHostTest :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64

# Generate HTML/XML Kover reports and enforce line-coverage gate
./gradlew koverXmlReport koverHtmlReport koverVerify

# Run Detekt static analysis across all KMP modules
./gradlew detekt

# Start Firebase Auth (9099), Firestore (8080), and Emulator UI (4000)
npx -y firebase-tools@latest emulators:start --only auth,firestore

# Validate Firestore Security Rules without deploying
npx -y firebase-tools@latest deploy --only firestore:rules --dry-run --non-interactive

# Run automated Firestore Security Rules emulator unit tests (uses firebase-tools@latest on JDK 25)
npx -y firebase-tools@latest emulators:exec --project demo-semi-rules-test --only firestore "npm --prefix rules-tests test"

# Deploy Firestore rules & indexes (once .firebaserc is configured)
npx -y firebase-tools@latest deploy --only firestore --non-interactive

# Deploy classic static Firebase Hosting (/join/** invite landing page + /.well-known/assetlinks.json)
npx -y firebase-tools@16.0.1 deploy --only hosting --non-interactive
```

### Code Coverage (Kotlinx Kover `0.9.11`)
- Configured across all 9 KMP modules via `SemiKmpLibraryConventionPlugin` and aggregated in root [`build.gradle.kts`](../build.gradle.kts).
- **Exclusions:** `@Composable` and `@Preview` functions, generated Compose/Kotlin classes (`*ComposableSingletons*`, `*BuildConfig*`, `*.Res`, `*.Res$*`, `*$$serializer`, `semi.*.generated.resources`), synthetic Compose UI lambda host files (`id.aktiadi.semi.feature.*.*ScreenKt*`, `id.aktiadi.semi.feature.*.*SheetsKt*`, `id.aktiadi.semi.AppKt*`, `id.aktiadi.semi.core.ui.components.CommonComponentsKt*`), Firebase SDK wrappers (`id.aktiadi.semi.core.data.firebase`), platform UI bridges (`id.aktiadi.semi.core.ui.platform`), and theme tokens (`id.aktiadi.semi.core.ui.theme`).
- **Enforced baseline:** `koverVerify` enforces a minimum **`86%`** overall line-coverage threshold (measured baseline **`87.3%`** line / **`57.1%`** branch across all 13 ViewModels incl. `MviViewModel`, 5 UseCases, 6 Validations, `:core:model`, and `composeApp` companion actions; raise this floor as test coverage grows).
- **Reports:** `build/reports/kover/html/index.html` and `build/reports/kover/report.xml` (published to GitHub Actions Step Summary and uploaded as `kover-coverage-report` for 14 days).

- **Machine-Readable Knowledge Base:** Updated for `SEMI-20` (`globalIngredients`, `CanonicalIngredientCatalog`, `CanonicalIngredientValidation`, `FirestoreCanonicalIngredientRepository`, `IngredientForm`), `SEMI-21` (`recipeGroups`, `globalRecipes`, `RecipeScope`, `RecipeSimilarityMatcher`, cross-language canonical recipe matching/cooking, composite index `groupId ASC, updatedAt DESC`), `SEMI-22` (Android Jetpack Glance `1.2.0` `QuickSubtractWidget`, iOS `AppIntents` shortcuts in `iOSApp.swift`, `WidgetStockSelector`, `WidgetStockActionRunner`, `WidgetStockBridge`), `SEMI-23` (`ThemeMode`, `ThemePreferences`, `ThemeController`, dynamic edge-to-edge `SystemBarStyle` & iOS `overrideUserInterfaceStyle`), `SEMI-24` (classic Spark-free Firebase Hosting static invite landing page at `hosting/public/`, `/join/**` rewrite, `/.well-known/assetlinks.json` for Android App Links, strict CSP/frame/referrer headers) &amp; `SEMI-28` (`/privacy` and `/delete-account` Play Store compliance pages), `SEMI-30` (shared Spark-free phone-relayed watch sync contract `WatchModels`/`WatchActionRunner`/`WatchSyncBridge` + `:wearApp` Wear OS Compose M3 companion app sharing `applicationId = id.aktiadi.semi`), `SEMI-31` (iOS `WatchConnectivity` bridge `WatchSessionManager.swift` + embedded `SEMIWatch` SwiftUI watchOS `10.0+` companion app with zero committed `DEVELOPMENT_TEAM`), `SEMI-25` (Bundle A security hardening: `firestore.rules` append-only prefix preservation, list/number finiteness bounds, `createdBy` pinning, owner-orphan delete guard, `PhotoBridge` 20 MiB / 12,000 px / 2,048 px limits, Android `network_security_config.xml` cleartext opt-out, `AppLockController` monotonic clock + sign-out reset, `AuthScreen` password clearing, sanitized `AppError` messages, SHA-pinned GitHub Actions, `permissions: contents: read`, and `firebase-tools@16.0.1`), `SEMI-37` (`PurchaseTaxCalculator` in `:core:model` with integer-safe percentage & fixed-amount largest-remainder tax allocation across taxable `LogPurchaseLineInput` items, `isTaxExempt` per-item toggle, live preview in `LogPurchaseScreen`, and edit-mode `NONE` reset so zero `firestore.rules` changes are required), and `SEMI-38` (`activeBatchCount` optional int `>= 0` on `ingredients` in `firestore.rules`, **25/25** emulator tests; `LEVEL`-mode `Full / Low / Out` tracks the active open FEFO container while extra packs are auto-split as unopened backup containers, auto-opening the next backup as `Full` on `Out` with atomic Undo via `restoreStapleContainer` and backwards-compatible `decodeIfPresent` in `SEMIWatch`), and `SEMI-39` (`IngredientMergeHelper` in `:core:model` with KMP-safe CJK/Kana tokenization, `previewMergeIngredients`/`mergeIngredients` in `FirestoreInventoryRepository` re-parenting all 5 household subcollections in `<= 450`-op chunks with `priceHistory` updating `ingredientId` only and source soft-deleted last, Fridge duplicate hint, and Detail `MergeIngredientSheet` with widget-pin transfer and non-PII `ingredient_merged` telemetry — zero `firestore.rules` changes), and `SEMI-40` (`ContainerSplitHelper` in `:core:model`, `addBatches`/`splitBatch`/`initialBatchCount` and `adjustStock` `LEVEL` sync in `FirestoreInventoryRepository`, `Adjust`/`Log Waste`/`Split` on `LEVEL` containers, `Count` in `BatchEditorSheet` & `AddIngredientSheet`, `usualPackQty` for `LEVEL`, and oversized `Out` confirmation guards — zero `firestore.rules` changes), and `SEMI-41` (`StockReductionHelper` in `:core:model`, `clearAllStock` in `FirestoreInventoryRepository` via `commitMergeOpsChunked` keeping ingredient/recipes/price history intact, reduction-only Fridge `EXACT` cards with base step + promoted bigger step + `MoreVert` overflow menu / **Custom reduce…** / **Clear all stock**, Detail summary quick-reduce buttons, and exact-precision preset chips in `AdjustOrWasteDialog(allowIncrease)` — zero `firestore.rules` changes), and `SEMI-42` (removed `macos-latest` `ios-compile` job from `ci.yml`; iOS/watchOS verified locally on macOS only), and `SEMI-43` (CMP `1.13.0` native iOS/Android credential autofill via `ContentType` + `LocalAutofillManager.commit()` before `ClearSensitiveFields` on `AuthScreen`, `jetpack-compose-performance` audit fixes across `CoachMarkHost`/`CommonComponents`/list screens, Kotlin `2.5.0` `ReturnValueCheckerMode.Full` across KMP/`:androidApp`/`:wearApp`, and Dependabot PRs #36 (`@firebase/rules-unit-testing ^6.0.0`, `firebase ^13.5.1`) & #53 (`play-services-wearable 20.0.1`) merged), and `SEMI-44` (tester bug report & feedback system with zero Firestore changes: `FeedbackModels`/`FeedbackLinkBuilder` in `:core:model`, `FeedbackBridge` in `:core:ui` + `feedback_attachments` in `file_paths.xml`, `FeedbackSheet` wired into `ManageHomeScreen` & `AuthScreen`, CSP-compliant `hosting/public/feedback.html` at `semi.aktiadi.id/feedback`, structured `.github/ISSUE_TEMPLATE/{bug-report,suggest-idea,feedback,config}.yml`, and secret-driven `.github/workflows/sync-feedback-to-jira.yml`).
- **Jira + Multi-Surface Docs Process:** Standard workflow documented in `AGENTS.md` §6 and `.agents/skills/semi-release-pr/SKILL.md`: create `SEMI-XX` ticket with Specs & Implementation Plan before coding, update repo + Confluence docs, post Walkthrough & PR link on merge, transition to `Done`.

### CI & Distribution Pipelines
- **[`.github/workflows/ci.yml`](../.github/workflows/ci.yml):**
  - Pinned to exact 40-char Action SHAs with `permissions: contents: read` and an expanded public-repo hygiene check (secrets, keystores/certs, service-account JSON, API keys, case-insensitive Atlassian URLs).
  - `android-and-common-tests` (`ubuntu-latest`) runs on pushes/PRs to `main` using JDK 25 and a placeholder `androidApp/google-services.json`, running Detekt and generating Kover HTML/XML reports via `./gradlew detekt testAndroidHostTest koverXmlReport koverHtmlReport :androidApp:assembleDebug :wearApp:assembleDebug :wearApp:testDebugUnitTest`, enforcing the baseline via `./gradlew koverVerify`, posting a Markdown coverage table to `$GITHUB_STEP_SUMMARY`, and uploading `kover-coverage-report` for 14 days (even if `koverVerify` fails).
  - iOS & watchOS builds are compiled locally on macOS only (no `macos-latest` GitHub Actions job; removed in `SEMI-42`).
  - `firestore-rules-tests` (`ubuntu-latest`) runs `@firebase/rules-unit-testing` (`25/25` cases) against the local Firestore Emulator (`firebase-tools@16.0.1` on JDK 25) via `npm --prefix rules-tests ci`.
- **[`.github/workflows/distribute-android.yml`](../.github/workflows/distribute-android.yml):**
  - Pinned to exact Action SHAs with `permissions: contents: read`, `"$RUNNER_TEMP"` quoting, `firebase-tools@16.0.1`, and `TESTER_GROUPS` regex allowlist validation (`^[a-zA-Z0-9,._-]+$`).
  - Automatically runs on code `push` to `main` (skipping `docs/**`, `**/*.md`, `.agents/**`, `llms.txt`, and `.github/pull_request_template.md`), running `./gradlew testAndroidHostTest` before building and uploading the R8-minified `release` APK (`isMinifyEnabled = true`, `isShrinkResources = true`, `androidApp/proguard-rules.pro`) with dynamic `ANDROID_VERSION_CODE=${github.run_number}` / `ANDROID_VERSION_NAME=0.1.${github.run_number}` to `internal-testers` and release notes derived from the commit subject.
  - Also supports manual `workflow_dispatch` on `main` to build `release` or `debug` APK/AAB with custom tester groups or release notes.
  - Uploads GitHub Actions Artifacts for `debug` builds only (retained 7 days; `release` builds distribute directly to Firebase App Distribution).
  - **Required GitHub Actions Secrets:**
    - `GOOGLE_SERVICES_JSON_B64` — base64-encoded `androidApp/google-services.json`.
    - `FIREBASE_ANDROID_APP_ID` — Firebase Android App ID.
    - `FIREBASE_SERVICE_ACCOUNT_JSON` — service account JSON with Firebase App Distribution Admin role.
    - Release builds only: `ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
- **iOS & watchOS Distribution Constraint (Permanent — Free Apple ID Only):**
  - Assume a paid **Apple Developer Program Team ID** will **never** exist for SEMI. Both `iosApp` and `SEMIWatch` are installed directly onto devices via **Xcode sideloading** using a free personal Apple ID (7-day expiry, rebuilt from Xcode on macOS).
  - Do **not** add or require App Store Connect distribution, Firebase App Distribution for iOS (Ad Hoc provisioning), Sign in with Apple, App Groups (`group.*`), APNs / Push Notifications, or HTTPS iOS Universal Links (`apple-app-site-association` / `applinks:` Associated Domains).
  - Supported free-Apple-ID capabilities: `Email/Password` Auth, custom `semi://join/{code}` URL scheme, `UserDefaults.standard`, `AppIntents` Shortcuts, and `WatchConnectivity`.
