---
id: semi-module-map
audience: ai-agents
updated: 2026-12-27
---

# SEMI Module Map

Compact ownership and dependency boundary reference for the 10-module Gradle graph + `build-logic/` + `iosApp/`.

| Module / Dir | Plugin | Role | Key Entry Files | Allowed Deps | Forbidden |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `:androidApp` | `com.android.application` | Thin Android host (`allowBackup="false"`), Koin bootstrap, `google-services.json` | `SemiApplication.kt`, `MainActivity.kt` | `:composeApp` | Domain/Firestore business logic |
| `:composeApp` | `semi.kmp.compose` | Shared KMP root, 4-tab bar (`Home \| Fridge \| Recipes \| Shopping`), `@Serializable` nav, Koin wiring | `App.kt`, `SemiAndroidBootstrap.kt`, `MainViewController.kt` | `:core:*`, `:feature:*` | `com.android.application` |
| `:core:model` | `semi.kmp.library` | Pure models, `CanonicalIngredientCatalog`, `RecipeSimilarityMatcher`, `IngredientShelfLifeGuidelines`, `Money`/`CurrencySpec`, `Units`, `FoodSafetyGuidelines`, `NutritionModels`, `PackSizeCalculator`, `DateAndTextHelpers` | `Entities.kt`, `Enums.kt`, `CanonicalIngredientCatalog.kt`, `RecipeSimilarityMatcher.kt`, `Money.kt`, `Units.kt`, `DateAndTextHelpers.kt` | None (stdlib/kotlinx) | Firebase, Compose, `:core:domain`, `:feature:*` |
| `:core:domain` | `semi.kmp.library` | `AppResult`/`AppError`, `PhotoStorage`, `SessionManager`, repository interfaces (`CanonicalIngredientRepository`, etc.), `CanonicalIngredientValidation`, `ShoppingListPlannerUseCase`, use cases | `AppResult.kt`, `Repositories.kt`, `CanonicalIngredientValidation.kt`, `UseCases.kt`, `ShoppingListPlannerUseCase.kt`, `PhotoStorage.kt` | `:core:model` | GitLive Firebase, Compose, `:core:data-firebase`, `:feature:*` |
| `:core:data-firebase` | `semi.kmp.library` | GitLive `3.0.0` Auth/Firestore/Analytics/Crashlytics impls, `FirebaseInitializer`, `FirebaseTelemetry`, `FirestoreCanonicalIngredientRepository`, `FirestoreRecipeRepository` (global + household + variant groups), `FirestoreShoppingListRepository`, `NativePhotoBlobStore` | `FirebaseInitializer.kt`, `FirebaseTelemetry.kt`, `FirestoreCanonicalIngredientRepository.kt`, `FirestoreRecipeRepository.kt`, `FirestoreShoppingListRepository.kt`, `FirestorePhotoStorage.kt`, `NativePhotoBlobStore.*.kt` | `:core:model`, `:core:domain` | `:core:ui`, `:feature:*` |
| `:core:ui` | `semi.kmp.compose` | Fresh Kitchen M3 theme, `MviViewModel`, shared components (`NutritionSummaryCard`, `LeftoverMealCard`, `PhotoViewerDialog`), `expect/actual` bridges | `MviViewModel.kt`, `SemiTheme.kt`, `CommonComponents.kt`, `PhotoBridge.*.kt` | `:core:model`, `:core:domain` | `:core:data-firebase`, `:feature:*` |
| `:feature:household` | `semi.kmp.feature` | Auth, onboarding, Home tab, live cycle spend, Eat First leftovers, household switcher, roles, invites | `HomeScreen.kt` | `:core:model`, `:core:domain`, `:core:ui` | `:core:data-firebase`, `:feature:finance` |
| `:feature:inventory` | `semi.kmp.feature` | Fridge tab, zones, expiry batches, quick `+/-`, waste, reconciliation, batch photos, optional nutrition, Price Book card | `FridgeViewModel.kt`, `FridgeScreen.kt`, `FridgeSheets.kt`, `IngredientDetailViewModel.kt`, `IngredientDetailScreen.kt`, `IngredientDetailSheets.kt` | `:core:model`, `:core:domain`, `:core:ui` | `:core:data-firebase`, `:feature:finance` |
| `:feature:recipes` | `semi.kmp.feature` | Recipes tab (global Dish variant grouping, scope filter, alias search), CRUD editor (Global/Private toggle, live similar-dish suggestions), Fork as Variant, Publish to Global, Ready/Almost-Ready canonical matcher, *Cook This* FEFO, leftovers Eat First, GGL nutrition | `RecipesScreen.kt`, `RecipeDetailViewModel.kt`, `RecipeDetailScreen.kt`, `RecipeDetailSheets.kt`, `RecipeEditorScreen.kt` | `:core:model`, `:core:domain`, `:core:ui` | `:core:data-firebase`, `:feature:finance` |
| `:feature:shopping` | `semi.kmp.feature` | Shopping tab, rolling list, sync low stock, trip budget cap, Fit to Budget, Complete Trip, fast purchase logger, receipt photos, purchase detail/delete | `ShoppingViewModel.kt`, `ShoppingScreen.kt`, `ShoppingSheets.kt`, `LogPurchaseViewModel.kt`, `LogPurchaseScreen.kt`, `LogPurchaseSheets.kt`, `PurchaseDetailScreen.kt` | `:core:model`, `:core:domain`, `:core:ui` | `:core:data-firebase`, `:feature:finance` |
| `build-logic/` | Gradle included build | Convention plugins sharing `compileSdk 37.2`, targets, and deps | `SemiKmpLibraryConventionPlugin.kt`, `SemiKmpComposeConventionPlugin.kt`, `SemiFeatureConventionPlugin.kt` | Gradle/AGP/Kotlin APIs | App runtime code |
| `iosApp/` | Xcode SPM project | iOS `15.0+` host linking `firebase-ios-sdk` (`FirebaseAuth`, `FirebaseFirestore`, `FirebaseAnalytics`, `FirebaseCrashlytics`) | `project.pbxproj`, `iOSApp.swift`, `ContentView.swift` | `ComposeApp` framework, SPM Firebase | CocoaPods, sandboxed Gradle phase |

> Phase 4 note: `:feature:finance` is reserved and **must remain decoupled** from `:feature:inventory` (optional `linkedPurchaseId` bridge only).
