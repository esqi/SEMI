---
id: semi-gotchas
audience: ai-agents
updated: 2027-01-02
---

# SEMI Engineering Gotchas (`KB-001`–`KB-022`)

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
- **Why:** This repository uses Git's SHA-256 object format; without it, `actions/checkout` initializes a SHA-1 repo and fails with `fatal: couldn't find remote ref`.
- **Files:** `.github/workflows/ci.yml`, `.github/workflows/distribute-android.yml`
- **Check:** Verify `CI/android-and-common-tests` and `CI/firestore-rules-tests` pass the Checkout step on PRs.

## KB-012 — Compose Edge-to-Edge Nested `Scaffold`, `IME` & Display Cutouts
- **Rule:** Set `contentWindowInsets = WindowInsets(0, 0, 0, 0)` on the outer tab shell `Scaffold` and pass `.padding(innerPadding).consumeWindowInsets(innerPadding)` to `NavHost`; scrollable screens using `imePadding()` must call `.consumeWindowInsets(innerPadding)` first; screens without a `TopAppBar` should use `WindowInsets.safeDrawing.only(Top + Horizontal)`.
- **Why:** Prevents double status-bar gaps above `TopAppBar`, dead bottom-bar gaps above the keyboard, and landscape/foldable display-cutout clipping.
- **Files:** `composeApp/src/commonMain/kotlin/id/aktiadi/semi/App.kt`, `feature/household/src/commonMain/kotlin/id/aktiadi/semi/feature/household/ManageHomeScreen.kt`, `OnboardingScreen.kt`, `feature/inventory/src/commonMain/kotlin/id/aktiadi/semi/feature/inventory/FridgeScreen.kt`, `IngredientDetailScreen.kt`
- **Check:** Inspect portrait, landscape, and open-keyboard layouts on Android.

## KB-013 — Firestore 500-op `WriteBatch`, Atomic `photoBlobs` & UTF-8 Byte Caps
- **Rule:** Chunk bulk `WriteBatch` ops (`<= 450`), delete removed/replaced `photoBlobs` inside the same `WriteBatch`, wrap ViewModel photo rollback deletes in `withContext(NonCancellable)`, guard `WASTE`/`COOK` to negative deltas, and validate `name`/`note` lengths by UTF-8 bytes (`encodeToByteArray().size`).
- **Why:** Prevents 500-op batch failures, Spark storage blob leaks on cancellation/offline, positive waste audit events, and CJK/emoji rejections under Firestore `string.size()`.
- **Files:** `core/data-firebase/src/commonMain/kotlin/id/aktiadi/semi/core/data/firebase/FirestoreInventoryRepository.kt`, `core/domain/src/commonMain/kotlin/id/aktiadi/semi/core/domain/InventoryValidation.kt`, `feature/inventory/src/commonMain/kotlin/id/aktiadi/semi/feature/inventory/FridgeScreen.kt`, `IngredientDetailScreen.kt`
- **Check:** `./gradlew testAndroidHostTest`

## KB-014 — KMP Camera/Photo State, Temp Cleanup & Off-Main iOS Decoding
- **Rule:** Persist sheet visibility, editing batch ID, and active photo target with `rememberSaveable`; delete Android `FileProvider` temp files on cancel and launch error; run iOS `UIImageJPEGRepresentation`, `NSData.toByteArray()`, and `decodeImageBitmap` on `Dispatchers.Default`, retain UIKit picker delegates in a set, and resolve presenters via `connectedScenes` (never deprecated `keyWindow`).
- **Why:** Prevents lost camera captures on Activity recreation, orphaned cache files, main-thread UI freezes, and dropped iOS picker callbacks.
- **Files:** `core/ui/src/androidMain/kotlin/id/aktiadi/semi/core/ui/platform/PhotoBridge.android.kt`, `core/ui/src/iosMain/kotlin/id/aktiadi/semi/core/ui/platform/PhotoBridge.ios.kt`, `core/ui/src/commonMain/kotlin/id/aktiadi/semi/core/ui/components/CommonComponents.kt`, `feature/inventory/src/commonMain/kotlin/id/aktiadi/semi/feature/inventory/FridgeScreen.kt`, `IngredientDetailScreen.kt`
- **Check:** `./gradlew :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64`

## KB-015 — Koin `viewModelOf` / `singleOf` Ignores Kotlin Default Arguments
- **Rule:** Never bind constructors containing non-DI default parameters (e.g., `todayProvider: () -> LocalDate = { todayLocalDate() }`) with `viewModelOf` / `singleOf` / `factoryOf`. Use explicit `viewModel { ... }` / `single { ... }` lambdas and add a `koinApplication` DI resolution test in `commonTest`.
- **Why:** Koin's `*Of` DSL generates `get()` for every constructor parameter, throwing `NoDefinitionFoundException` at runtime even when Kotlin default values exist.
- **Files:** `feature/inventory/src/commonMain/kotlin/id/aktiadi/semi/feature/inventory/FridgeScreen.kt`, `feature/inventory/src/commonTest/kotlin/id/aktiadi/semi/feature/inventory/InventoryViewModelsTest.kt`
- **Check:** `./gradlew testAndroidHostTest`

## KB-016 — GitLive `3.0.0` Rejects `DocumentSnapshot.get<List<Map<String, Any?>>>`
- **Rule:** Never decode nested Firestore lists/maps with `Any` in GitLive `3.0.0` (`getOrNull<List<Map<String, Any?>>>`). Define a `@Serializable` DTO with explicit typed fields and decode via `getOrNull<List<MyDto>>(...)` (keeping `Map<String, Any>` with omitted nulls for rule-strict writes if needed).
- **Why:** GitLive `3.0.0` emits an unguarded `SerializersKt.noCompiledSerializer("kotlin.Any")` on `DocumentSnapshot.get<T>`, throwing `SerializationException` at runtime and silently returning empty collections inside `getOrNull`/`try-catch`.
- **Files:** `core/data-firebase/src/commonMain/kotlin/id/aktiadi/semi/core/data/firebase/FirestorePurchaseRepository.kt`
- **Check:** Verify nested list reads decode into typed DTOs on both Android and iOS builds.

## KB-017 — Global Firestore Collections & KMP Non-ASCII Safety
- **Rule:** Bound every top-level global Firestore query with `.limit(...)`, guard initial overlay fetches with a single-flight `Mutex` covering the check + network call, use `firestore.runTransaction` for concurrent append-only alias/token merges, enforce `createdAt == request.time` / `updatedAt == request.time` in `firestore.rules`, and commit local household writes *before* mutating non-deletable global catalogs. In KMP code, use explicit Unicode char ranges (never Java-only `\p{IsHan}` regexes) and deterministic hashes (e.g., FNV-1a hex) instead of a shared ASCII fallback slug like `"item"` for non-ASCII names.
- **Why:** Protects Spark-plan read quotas, prevents concurrent alias loss and timestamp-pinning abuse, avoids polluting global catalogs on failed local writes, avoids iOS Kotlin/Native regex crashes, and prevents unrelated Japanese/non-ASCII ingredients from colliding into a single canonical ID.
- **Files:** `core/model/src/commonMain/kotlin/id/aktiadi/semi/core/model/CanonicalIngredientCatalog.kt`, `core/data-firebase/src/commonMain/kotlin/id/aktiadi/semi/core/data/firebase/FirestoreCanonicalIngredientRepository.kt`, `firestore.rules`
- **Check:** `./gradlew -Pkotlin.incremental=false testAndroidHostTest :composeApp:compileKotlinIosSimulatorArm64` and `emulators:exec --only firestore "npm --prefix rules-tests test"`.

## KB-018 — R8 Full Mode Strips `WorkDatabase_Impl` & `InputMerger` Constructors (Glance `1.2.0`)
- **Rule:** Keep explicit `{ <init>(); }` constructors for `* extends androidx.room.RoomDatabase` and `* extends androidx.work.InputMerger` in `androidApp/proguard-rules.pro`.
- **Why:** `androidx.glance:glance-appwidget:1.2.0` transitively pulls in `androidx.work:work-runtime:2.7.1` and `androidx.room:room-runtime:2.2.5`, whose consumer ProGuard rules keep the class names *without* `{ <init>(); }`. Under AGP 9.5.3's R8 full mode, their default constructors are stripped, causing a cold-start `StartupException` (`Failed to create an instance of androidx.work.impl.WorkDatabase`) inside `InitializationProvider`.
- **Files:** `androidApp/proguard-rules.pro`
- **Check:** `./gradlew :androidApp:assembleRelease` and verify `WorkDatabase_Impl.<init>()V`, `OverwritingInputMerger.<init>()V`, and `ArrayCreatingInputMerger.<init>()V` via `dexdump`.

## KB-019 — Jetpack Glance `LazyColumn` Reserves Negative `itemId`s
- **Rule:** Mask hash-based `LazyColumn` `itemId`s to non-negative 63-bit values (`hash and Long.MAX_VALUE`, via `WidgetStockSelector.stableWidgetItemId`), observe `WidgetStockActions.observeSnapshot()` reactively inside `provideContent`, and forward `GlanceAppWidget.onCompositionError` to `ErrorReporter` (Crashlytics).
- **Why:** `androidx.glance:glance-appwidget:1.2.0` rejects any `itemId <= -4611686018427387904L` (25% of signed 64-bit hashes per item) with `IllegalArgumentException`, catches it inside `onCompositionError`, and renders `"Can't show content"` without reporting to Crashlytics.
- **Files:** `core/model/src/commonMain/kotlin/id/aktiadi/semi/core/model/WidgetModels.kt`, `androidApp/src/main/kotlin/id/aktiadi/semi/widget/QuickSubtractWidget.kt`, `core/ui/src/commonMain/kotlin/id/aktiadi/semi/core/ui/platform/WidgetStockBridge.kt`
- **Check:** `./gradlew testAndroidHostTest :androidApp:assembleRelease` (`WidgetStockSelectorTest.stableWidgetItemIdIsAlwaysNonNegativeAndDeterministic`).

## KB-020 — `LEVEL`-Mode Staple Container Backups & Zero-Quantity Batch Filtering
- **Rule:** Treat `TrackingMode.LEVEL` (`Full / Low / Out`) as the state of the **active open container** (first `remainingQty > 1e-9` active `StockBatch` in FEFO order). Always count and select `LEVEL` containers using `remainingQty > 1e-9 && remainingQty.isFinite()` (never `.isEmpty()`), auto-split `LEVEL` packs on purchase (with `ops.size <= MAX_ATOMIC_BATCH_OPS` guard in both `logPurchase` and `updatePurchase`), clear deleted `photoBlobs` refs on soft-deleted batches while preserving `remainingQty` for Undo (`restoreStapleContainer`), and decode new DTO fields with `decodeIfPresent` in `iosApp/SEMIWatch/WatchModels.swift`.
- **Why:** `updateBatch` allows `qty = 0` (`allowZero = true`); counting zero-qty batches as open/backup containers triggers bogus `"opened next backup"` states and leaves `activeBatchCount = 0` with `stapleLevel = FULL`. Missing `decodeIfPresent` breaks existing watch snapshots on upgrade.
- **Files:** `firestore.rules`, `core/model/src/commonMain/kotlin/id/aktiadi/semi/core/model/DateAndTextHelpers.kt`, `WidgetModels.kt`, `core/data-firebase/src/commonMain/kotlin/id/aktiadi/semi/core/data/firebase/FirestoreInventoryRepository.kt`, `FirestorePurchaseRepository.kt`, `iosApp/SEMIWatch/WatchModels.swift`
- **Check:** `./gradlew testAndroidHostTest :wearApp:testDebugUnitTest :composeApp:compileKotlinIosSimulatorArm64` and `emulators:exec --only firestore "npm --prefix rules-tests test"`.

## KB-021 — Credential Autofill Commit Ordering, Compose `Modifier.Node` & Kotlin `2.5.0` `ReturnValueCheckerMode.Full`
- **Rule:** On `AuthScreen`, keep `AuthScreen` mounted in `App.kt` while `isEmailAuthInFlight` is true (using `holdAuthForAutofill`) so Firebase's early `authStateChanged` does not unmount fields before `LocalAutofillManager.current?.commit()` runs after `AuthEffect.CommitAutofill`; then dispatch `AuthIntent.ClearSensitiveFields` and clear `holdAuthForAutofill` (rely on `AuthViewModel.onCleared()` instead of `DisposableEffect.onDispose` so rotation does not wipe typed passwords). In `CoachMarkHost`, use `ModifierNodeElement` + `CoachMarkTargetNode` (re-registering `newId` in `updateId` when attached), deduplicate `CoachMarkRegistry.update`, derive presence with `derivedStateOf`, and isolate overlay collection in `CoachMarkOverlayLayer`. Keep `returnValueCheckerMode.set(ReturnValueCheckerMode.Full)` (PascalCase enum) on KMP, `:androidApp`, and `:wearApp`, using explicit `val _ = ...` only for intentionally best-effort calls. Note: `ScalingLazyListScope.items` in Wear Compose `1.5.0` has no `contentType` parameter.
- **Why:** Clearing `password` synchronously before `commit()` saves empty credentials; `Modifier.composed` and reading `registry.get(id)` directly cause extra subcomposition/recomposition on scroll; `ReturnValueCheckerMode.Full` catches silently dropped `AppResult` or repository return values.
- **Files:** `composeApp/src/commonMain/kotlin/id/aktiadi/semi/App.kt`, `feature/household/src/commonMain/kotlin/id/aktiadi/semi/feature/household/AuthScreen.kt`, `core/ui/src/commonMain/kotlin/id/aktiadi/semi/core/ui/components/CoachMarkHost.kt`, `build-logic/src/main/kotlin/SemiKmpLibraryConventionPlugin.kt`, `androidApp/build.gradle.kts`, `wearApp/build.gradle.kts`
- **Check:** `./gradlew -Pkotlin.incremental=false detekt testAndroidHostTest koverVerify :androidApp:assembleDebug :wearApp:assembleDebug :wearApp:testDebugUnitTest :composeApp:compileKotlinIosSimulatorArm64`

## KB-022 — Feedback Screenshot `FileProvider`, Hosting CSP & Secret-Driven Jira Sync
- **Rule:** Declare `<cache-path name="feedback_attachments" path="feedback_attachments/" />` in `androidApp/src/main/res/xml/file_paths.xml`, handle `hosting/public/feedback.html` buttons strictly via JS (`event.preventDefault()`) to comply with `form-action 'none'`, keep `FeedbackArea.displayLabel` aligned across `FeedbackModels.kt`, `feedback.html`, and `.github/ISSUE_TEMPLATE/*.yml`, and keep `sync-feedback-to-jira.yml` reading `JIRA_BASE_URL`/`JIRA_EMAIL`/`JIRA_API_TOKEN`/`JIRA_PROJECT_KEY` strictly via `env:` without ever printing or commenting `JIRA_BASE_URL`.
- **Why:** Prevents runtime `IllegalArgumentException` from `FileProvider`, CSP-blocked form submits, broken GitHub dropdown pre-fill, and accidental leakage of private Atlassian tenant URLs.
- **Files:** `androidApp/src/main/res/xml/file_paths.xml`, `core/model/src/commonMain/kotlin/id/aktiadi/semi/core/model/FeedbackModels.kt`, `core/ui/src/commonMain/kotlin/id/aktiadi/semi/core/ui/platform/FeedbackBridge.kt`, `feature/household/src/commonMain/kotlin/id/aktiadi/semi/feature/household/FeedbackSheet.kt`, `hosting/public/feedback.html`, `.github/workflows/sync-feedback-to-jira.yml`
- **Check:** `ruby -ryaml -e 'YAML.load_file(".github/workflows/sync-feedback-to-jira.yml"); Dir[".github/ISSUE_TEMPLATE/*.yml"].each { |f| YAML.load_file(f) }'` and `./gradlew testAndroidHostTest :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64`
