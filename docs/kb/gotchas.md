---
id: semi-gotchas
audience: ai-agents
updated: 2026-12-24
---

# SEMI Engineering Gotchas (`KB-001`–`KB-011`)

Compact, ID-indexed rule cards for fast agent retrieval. Machine-readable equivalent lives in [`manifest.json`](manifest.json).

## KB-001 — AGP 9.x `:androidApp` / `:composeApp` Split
- **Rule:** Never apply `com.android.application` and `org.jetbrains.kotlin.multiplatform` in the same module.
- **Why:** AGP 9.0+ forbids combining both plugins; `:androidApp` hosts the Android app shell and depends on `:composeApp` (`com.android.kotlin.multiplatform.library`).
- **Files:** `androidApp/build.gradle.kts`, `composeApp/build.gradle.kts`
- **Check:** `./gradlew :androidApp:assembleDebug`

## KB-002 — `compileSdk 37.2` Minor API Syntax
- **Rule:** Configure `compileSdk { version = release(37) { minorApiLevel = 2 } }` from `gradle/libs.versions.toml`.
- **Why:** Compose Multiplatform `1.13.0` fails `checkDebugAarMetadata` on `compileSdk < 37.1`.
- **Files:** `gradle/libs.versions.toml`, `build-logic/src/main/kotlin/SemiKmpLibraryConventionPlugin.kt`
- **Check:** `./gradlew :androidApp:checkDebugAarMetadata`

## KB-003 — GitLive `3.0.0` Native `Blob` for `photoBlobs`
- **Rule:** Always write/read Firestore photo `bytes` through `NativePhotoBlobStore`, never as a raw `ByteArray` inside a GitLive `Map`.
- **Why:** GitLive `3.0.0` serializes `ByteArray` maps as Firestore arrays, failing `firestore.rules` `data.data is bytes`. Android uses `docRef.compat.set(payload)`; iOS uses `com.google.firebase.serialization.setData(payload)`; both wrap bytes with `Blob.fromBytes(bytes)` and read `snapshot.getBlob("data")?.toBytes()`.
- **Files:** `core/data-firebase/src/commonMain/kotlin/id/aktiadi/semi/core/data/firebase/NativePhotoBlobStore.kt`, `NativePhotoBlobStore.android.kt`, `NativePhotoBlobStore.ios.kt`
- **Check:** `npx -y firebase-tools@latest deploy --only firestore:rules --dry-run --non-interactive`

## KB-004 — Rethrow `CancellationException` in `runFirebaseCall`
- **Rule:** Catch and rethrow `CancellationException` before mapping `Exception` to `AppError`.
- **Why:** Swallowing cancellation breaks coroutine structured concurrency when `flatMapLatest` household listeners or screens cancel.
- **Files:** `core/data-firebase/src/commonMain/kotlin/id/aktiadi/semi/core/data/firebase/FirebaseInitializer.kt`
- **Check:** Inspect any new `try/catch` around `suspend` calls in `:core:data-firebase`.

## KB-005 — Koin Startup in Platform Entry Points Only
- **Rule:** Never call `startKoin` inside a `@Composable`.
- **Why:** Recomposition or recreation causes duplicate Koin startup crashes. Initialize once in `SemiApplication.onCreate()` (Android) and `initSemiIos()` (iOS).
- **Files:** `androidApp/src/main/kotlin/id/aktiadi/semi/SemiApplication.kt`, `composeApp/src/androidMain/kotlin/id/aktiadi/semi/SemiAndroidBootstrap.kt`, `composeApp/src/iosMain/kotlin/id/aktiadi/semi/MainViewController.kt`
- **Check:** Grep `startKoin` across `feature/` and `core/ui/`.

## KB-006 — Thread-Safe Init & Loud Debug Emulator Failure
- **Rule:** Keep `FirebaseInitializer.configureIfNeeded()` guarded by `@Volatile` + `withInitLock`, and never swallow emulator setup errors in debug builds.
- **Why:** Prevents init races and stops debug builds (`10.0.2.2` / `127.0.0.1`, Auth `9099`, Firestore `8080`) from silently hitting production data.
- **Files:** `core/data-firebase/src/commonMain/kotlin/id/aktiadi/semi/core/data/firebase/FirebaseInitializer.kt`
- **Check:** Verify `FirebaseEnvironment.isDebugBuild` branch has no silent `catch`.

## KB-007 — Xcode `ENABLE_USER_SCRIPT_SANDBOXING = NO`
- **Rule:** Keep `ENABLE_USER_SCRIPT_SANDBOXING = NO` in `iosApp`.
- **Why:** Xcode user script sandboxing blocks the Gradle `embedAndSignAppleFrameworkForXcode` build phase.
- **Files:** `iosApp/iosApp.xcodeproj/project.pbxproj`
- **Check:** `grep -n ENABLE_USER_SCRIPT_SANDBOXING iosApp/iosApp.xcodeproj/project.pbxproj`

## KB-008 — Compose Lifecycle, Callbacks & Bitmap Safety
- **Rule:** Use `collectAsStateWithLifecycle()`, `rememberUpdatedState` inside Android `ActivityResult` launchers, `Icons.AutoMirrored.Filled.List`, and `<= 1600 px` compression on `Dispatchers.Default` with `Bitmap.recycle()`.
- **Why:** Prevents background leak collection, stale lambda capture, RTL icon bugs, OOMs, and main-thread jank.
- **Files:** `core/ui/src/androidMain/kotlin/id/aktiadi/semi/core/ui/platform/PhotoBridge.android.kt`, `core/ui/src/commonMain/kotlin/id/aktiadi/semi/core/ui/mvi/MviViewModel.kt`
- **Check:** Review new composables and `PhotoBridge` edits.

## KB-009 — `ULong`-Safe Money Formatting
- **Rule:** Format `Long` minor-unit magnitudes via `ULong` conversion instead of `kotlin.math.abs(Long)`.
- **Why:** `abs(Long.MIN_VALUE)` overflows and remains negative.
- **Files:** `core/model/src/commonMain/kotlin/id/aktiadi/semi/core/model/Money.kt`
- **Check:** `./gradlew testAndroidHostTest` (`CurrencySpecTest`)

## KB-010 — Domain Math & Safety Guards
- **Rule:** Preserve unit conversion in FEFO (`ComputeFefoDeductionUseCase`), duplicate aggregation + `UnitFamily` mismatch flags (`CalculateRecipeMatchUseCase`), `NaN`/epsilon/`baseUnit` guards (`PackSizeCalculator`), `FRIDGE`/`FREEZER`-only leftovers (`FoodSafetyGuidelines`), and nullable `GglBadge?` when 0 ingredients have nutrition data (`NutritionEvaluator`).
- **Why:** Prevents silent math drift, invalid `PANTRY` leftover suggestions, and misleading green nutrition badges on empty estimates.
- **Files:** `core/domain/src/commonMain/kotlin/id/aktiadi/semi/core/domain/UseCases.kt`, `core/model/src/commonMain/kotlin/id/aktiadi/semi/core/model/FoodSafetyGuidelines.kt`, `core/model/src/commonMain/kotlin/id/aktiadi/semi/core/model/NutritionModels.kt`, `core/model/src/commonMain/kotlin/id/aktiadi/semi/core/model/PackSizeCalculator.kt`
- **Check:** `./gradlew testAndroidHostTest`

## KB-011 — `GIT_DEFAULT_HASH: sha256` in GitHub Actions
- **Rule:** Keep `env: GIT_DEFAULT_HASH: sha256` at workflow scope in `.github/workflows/ci.yml`.
- **Why:** This repository uses Git's SHA-256 object format; without it, `actions/checkout@v4` initializes a SHA-1 repo and fails with `fatal: couldn't find remote ref`.
- **Files:** `.github/workflows/ci.yml`
- **Check:** Verify `CI/android-and-common-tests` and `CI/ios-compile` pass the Checkout step on PRs.
