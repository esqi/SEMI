# SEMI — System Design & Requirements Document

> **Status:** v1.0 (Phase 1 MVP Complete — Epics SEMI-1..5 / SEMI-6..19)  
> **Project:** **SEMI** (*Stock, Expenses, Menu & Inventory*)  
> **Platforms:** Android & iOS (Kotlin Multiplatform + Compose Multiplatform)  
> **Backend:** Firebase (Auth + Cloud Firestore, via GitLive Firebase KMP SDK — Spark Free Plan compatible)  
> **Last Updated:** 2026-12-26  
> **Runbook:** [Engineering Knowledge Base & Runbook (`docs/knowledge-base.md`)](knowledge-base.md)

---

## 1. Project Vision & Delivery Strategy

### 1.1 Vision
SEMI is a **multi-tenant, closed-loop kitchen and household ledger** designed to eliminate triple manual entry across grocery buying, refrigerator/pantry inventory, and meal planning:

- **Buy → Stock & Price Book:** Recording a grocery purchase adds expiry-tracked ingredient batches into storage zones (`Fridge`, `Freezer`, `Pantry`) and logs unit price + store history.
- **Stock → Recipes:** Saved recipes evaluate against live household stock, highlighting meals ready to cook now (prioritizing expiring items) and almost-ready meals with exact deficits.
- **Deficits → Smart Shopping:** Missing recipe items and low-stock staples generate an estimated-cost shopping list with store suggestions drawn from past purchases, optionally capped to the money available for the trip.
- **Decoupled General Finance & Forecasting:** Everyday income, fixed bills, and non-grocery expenses live in a separate Finance ledger connected only by a thin optional link (`linkedPurchaseId`). It computes **"Safe-to-Spend"** remaining funds and feeds available grocery budget into the Shopping List so you can plan what fits your cash in hand before buying.
- **Commercialization Path:** Designed around a **Household** (`Home` / `Space` in the UI) multi-tenant container so partners share one home today, users can manage multiple homes/properties later, and paying households can be onboarded without schema rewrites.

### 1.2 Delivery Strategy — *"Build Thin, Architect Wide"*
Rather than building every feature (AI recipes, OCR, maps, full finance, billing) up front, SEMI follows **iterative, phase-based delivery (MVP first)**:

- **Why MVP-first wins here:** Grocery logging, unit entry, and expiry tracking only stick if they feel effortless during real supermarket trips and weeknight cooking. Shipping a tight Phase 1 loop lets you and your partner validate real kitchen friction quickly before investing in maps, OCR, AI, or SaaS billing.
- **What stays wide from Day 1 (non-negotiable foundations):**
  1. Multi-tenant `householdId` scoping on every shared record and Security Rule.
  2. Clean domain `Repository` interfaces isolating Compose UI and use cases from Firebase SDK specifics.
  3. Normalized base units (`g`, `mL`, `pcs`) plus lightweight staple status mode (`FULL` / `LOW` / `OUT`).
  4. Integer minor-unit money representation (`Long` + ISO-4217 currency code) to avoid floating-point rounding bugs.
  5. Strict module separation keeping Inventory/Recipes/Shopping cleanly decoupled from general Finance.

---

## 2. System Architecture & Firebase Decision

### 2.1 Technology Stack
| Layer | Choice | Rationale |
| :--- | :--- | :--- |
| **Shared UI & Navigation** | Compose Multiplatform `1.13.0` (Android + iOS, Fresh Kitchen Material 3 theme) + **JetBrains Compose Navigation `2.10.0`** (`@Serializable` routes) | Single declarative UI codebase with type-safe multiplatform navigation. |
| **Presentation & State** | **Strict MVI** (`MviViewModel<State, Intent, Effect>`, `StateFlow`, pure `Reducer`, `Channel<UiEffect>`) | Uniform, testable, replayable state management across all `:feature:*` modules. |
| **Language & Concurrency** | Kotlin `2.5.0`, Coroutines `1.11.0` & `Flow` | Reactive state streams across local cache and remote snapshots. |
| **Dependency Injection** | **Koin BOM `4.2.2`** (`koin-compose-viewmodel`), initialized in `SemiApplication` / `initSemiIos()` | Lightweight multiplatform DI across shared modules and Android/iOS entry points. |
| **Build & Android Tooling** | **JDK 25 LTS**, Gradle `9.9.4`, AGP `9.5.3` (`:androidApp` + `:composeApp` split), `compileSdk 37.2`, R8 release minification, `build-logic/` convention plugins | Satisfies AGP 9.x KMP plugin split, Compose Multiplatform `1.13.0` SDK requirement, and lean minified release builds. |
| **iOS SDK Integration** | **Swift Package Manager (SPM)** for `firebase-ios-sdk` + `iosApp` Xcode project (`ENABLE_USER_SCRIPT_SANDBOXING = NO`) | Consumes shared `ComposeApp` static framework without CocoaPods. |
| **Testing & CI** | `kotlin.test` + `kotlinx-coroutines-test` (`209+` passing), Kover `0.9.11` (`87.3%` line / `86%` gate), Detekt `2.0.0-alpha.8`, Firestore Security Rules emulator tests (`24/24` tests), GitHub Actions CI + Firebase App Distribution | Fast `commonTest` unit coverage, automated static analysis, rules verification, and automated Android build/distribution checks. |
| **Date / Time** | `kotlinx-datetime` `0.9.1` | Cross-platform expiry, UTC timestamps, and timezone-safe day calculations. |
| **Money Representation** | `Long` minor units + `String` ISO currency code (`ULong`-safe formatting) | Exact arithmetic; avoids floating-point drift and `Long.MIN_VALUE` overflow. |
| **Auth & Cloud Backend** | Firebase Auth + Cloud Firestore (**GitLive Firebase KMP SDK `3.0.0`**) | Fastest MVP path to multi-user Android/iOS real-time sync on the **100% free Firebase Spark plan** without operating custom servers. |
| **Photo Storage (Phase 1)** | Compressed `<= 150 KB` JPEG/WebP in Firestore `photoBlobs/{photoId}` behind `:core:domain` `PhotoStorage` (`expect/actual` native `Blob` via `NativePhotoBlobStore`) | Keeps receipts, barcodes, and expiry photos synced as native Firestore `bytes` on Spark (~7,000 photos in 1 GiB free tier), lazily fetched on tap. |
| **Future Cloud Compute** | Firebase Cloud Functions + Firebase AI Logic (Phase 2/3) | Server-side AI recipe generation, receipt OCR/barcode decoding over already-stored photos, and denormalized rollup consistency. |

### 2.2 Key Firebase Architectural Choice
For **Phase 1 (MVP)**, SEMI uses **Firestore's native offline persistence (local SQLite-backed cache) and real-time snapshot listeners** behind domain `Repository` interfaces in `:core:domain`.

- **Trade-off accepted:** Avoids building and debugging a custom Room KMP / SQLDelight ↔ Firestore sync engine during MVP, accelerating delivery to real household testing.
- **Escape hatch preserved:** Because ViewModels and use cases depend exclusively on `:core:domain` interfaces (never directly on Firestore documents), a local SQLite analytical cache or an alternative backend (e.g., Supabase/Postgres or Ktor) can be introduced behind `:core:data-*` later if query complexity or read costs justify it (see `[IMPROVE-3]`).

### 2.3 Module Boundaries
| Module | Responsibility |
| :--- | :--- |
| `:androidApp` | Thin Android application shell (`com.android.application`) with `SemiApplication` (Koin bootstrap), `MainActivity`, manifest (`allowBackup="false"`), and local `google-services.json`. |
| `:composeApp` | Shared KMP app library (`com.android.kotlin.multiplatform.library`), 4-tab bottom bar (`Home | Fridge | Recipes | Shopping`), type-safe `@Serializable` navigation graph, and Koin root wiring (`initSemiIos()`). |
| `:core:model` | Pure Kotlin domain models, value objects (`Money`, `CurrencySpec`, `Quantity`, `UnitType`), enums, and IDs. |
| `:core:domain` | Use cases, `AppResult<T>` / `AppError`, `SessionManager`, `PhotoStorage`, and `Repository` interfaces. |
| `:core:data-firebase` | GitLive Firebase Auth/Firestore implementations, `FirebaseInitializer` (debug emulator auto-connect), `WriteBatch` + `FieldValue.increment` writers, DTO mappers, and compressed `photoBlobs` `PhotoStorage` with native `Blob` adapter (`NativePhotoBlobStore`). |
| `:core:ui` | Fresh Kitchen Material 3 light/dark theme, `MviViewModel` base class, shared components (`MoneyText`, `ExpiryBadge`, `UnitPicker`, `PhotoThumbnail`, Empty/Error states), and thin `expect/actual` bridges (camera/gallery + `<= 150 KB` JPEG compression, `DeepLinkHandler`). |
| `:feature:household` | Authentication, onboarding, create/switch Household (`Home` / `Space`), member roles, and invites. |
| `:feature:inventory` | Ingredients catalog, storage zones, expiry batches, quick adjustments, waste logging, and purchase entry. |
| `:feature:recipes` | Recipe CRUD, Ready/Almost-Ready matcher, and *Cook This* flow. |
| `:feature:shopping` | Deficit & low-stock list generation, store/cost estimates, grouping, and *Complete Shopping Trip*. |
| `:feature:finance` | *(Phase 4, decoupled)* Income & general expense ledger (shared household + private personal scopes), linked via optional `linkedPurchaseId`. |

### 2.4 High-Level Architecture Diagram

```mermaid
flowchart TD
    UI["Compose Multiplatform UI (Android + iOS)"] --> VM["Shared KMP Feature ViewModels"]
    VM --> UC["Domain Use Cases (:core:domain)"]
    UC --> REPO["Repository Interfaces (:core:domain)"]
    REPO --> DATA["Firebase Data Layer (:core:data-firebase)"]
    REPO -. "Future escape hatch" .-> SQL["Local SQLite Cache / Alt Backend"]
    DATA --> SDK["GitLive Firebase KMP SDK (Offline SQLite Cache + Realtime Sync)"]
    SDK --> AUTH["Firebase Authentication"]
    SDK --> FS["Cloud Firestore (Multi-Tenant Rules + photoBlobs)"]
    FS -. "Phase 2/3 triggers" .-> CF["Cloud Functions (AI Recipes, Receipt OCR, Rollups)"]
```

### 2.5 KMP App Architecture & Project Configuration
- **Package / Bundle ID:** `id.aktiadi.semi` (base Kotlin package, Android `applicationId`, iOS `bundleId`).
- **Platform Targets:** Android `compileSdk 37.2` / `minSdk 26` / `targetSdk 37`; iOS `15.0+` (`iosArm64`, `iosSimulatorArm64`) via SPM `firebase-ios-sdk` + `iosApp` Xcode project (`ENABLE_USER_SCRIPT_SANDBOXING = NO`) consuming the shared `ComposeApp` static framework.
- **Gradle Configuration:** 11-module Phase 1 graph (`:androidApp`, `:wearApp`, `:composeApp`, `:core:model`, `:core:domain`, `:core:data-firebase`, `:core:ui`, `:feature:household`, `:feature:inventory`, `:feature:recipes`, `:feature:shopping`) + `build-logic/` convention plugins (`semi.kmp.library`, `semi.kmp.compose`, `semi.kmp.feature`) managed via `gradle/libs.versions.toml` (`Gradle 9.9.4`, `AGP 9.5.3`, `Kotlin 2.5.0`, `Compose 1.13.0`, `GitLive 3.0.0`, `Koin 4.2.2`; `:feature:finance` reserved for Phase 4).
- **Strict MVI Contract (`:core:ui`):** Every feature screen implements `MviViewModel<State, Intent, Effect>` exposing `StateFlow<UiState>`, sealed `UiIntent`, pure `Reducer`, and a `Channel<UiEffect>` for one-shot navigation/snackbars, collected via `collectAsStateWithLifecycle()`.
- **Typed Domain Results (`:core:domain`):** Repositories and use cases return `AppResult<out T>` (`Success` / `Failure(AppError)`) with exhaustive sealed `AppError` (`Validation`, `PermissionDenied`, `OfflineRequired`, `NotFound`, `Unknown`). `runFirebaseCall` explicitly rethrows `CancellationException`.
- **Thin Native `expect/actual` Bridges (`:core:ui`):** Camera/gallery picker + `<= 150 KB` JPEG compression (Android `ActivityResult`/`Bitmap`, iOS `PHPicker`/`UIImagePicker`/`jpegData`) and `DeepLinkHandler` flow—avoiding brittle third-party KMP camera plugins.
- **Hybrid Multi-Household Session (`:core:domain`):** `SessionManager` exposes `StateFlow<HouseholdId?>` (persisted locally + synced to `users/{uid}.defaultHouseholdId`). Repositories and use cases accept explicit `HouseholdId` parameters; ViewModels `flatMapLatest` on `activeHouseholdId` so switching homes re-subscribes listeners cleanly without hidden global state in tests.
- **Offline-First Firestore Write Policy (`:core:data-firebase`):** Default to `WriteBatch` + `FieldValue.increment` for all offline-capable kitchen mutations (*Log Purchase*, *Cook This*, *Complete Trip*, quick `+/-`); reserve online-required checks/batches for *Invite Redemption* and *Ownership Transfer* (returning `AppError.OfflineRequired` when offline).
- **Testing, Emulators & CI:** `kotlin.test` + `kotlinx-coroutines-test` unit tests in `:core:model` and `:core:domain`, Firebase Auth + Firestore Emulator Suite configured in `firebase.json`, and GitHub Actions CI running Android build + `commonTest`.

---

## 3. Multi-Tenant Firestore Data Structure

### 3.1 Collection Hierarchy
Every domain entity carries client-generated IDs (UUIDv7-style sortable strings), `createdAt`/`updatedAt` UTC timestamps, and soft-delete tombstones (`deletedAt: Instant?`) where history must be preserved.

```text
users/{userId}
  ├── profile / displayName / email / defaultHouseholdId
  ├── householdRefs/{householdId}              # Fast switcher metadata (name, role, currency)
  ├── personalTransactions/{txId}              # Private income & personal expenses (never shared)
  ├── personalBudgets/{budgetId}               # Private category/monthly limits (Phase 4)
  └── personalRecurringItems/{recurringId}     # Private expected income & fixed bills for forecasting (Phase 4)

inviteLookup/{inviteCode}                     # Top-level code -> householdId lookup (single-doc get only; list forbidden)

households/{householdId}                       # UI label: "Home" or "Space"
  ├── name, currencyCode, monthlyGroceryBudgetMinor?, budgetCycleStartDay (1-28, default 1), plan ("FREE"|"PRO"), memberIds[], createdAt, updatedAt
  ├── members/{userId}                         # role: "OWNER" | "MEMBER" | "VIEWER", joinedAt
  ├── invites/{inviteCode}                     # 6-char code, deepLinkUrl, role, expiresAt (7d), maxUses, createdBy
  ├── ingredients/{ingredientId}               # Canonical item + denormalized summaries (usualPackQty?, usualPackUnit?, nutritionPer100Unit?, needsReconciliation)
  ├── stockBatches/{batchId}                   # ingredientId, zone, remainingQty, expiryDate?, unitCostMinor, barcodePhotoId?, expiryPhotoId?
  ├── stockEvents/{eventId}                    # Append-only audit/delta log (+BUY, -COOK, -WASTE, ±ADJUST)
  ├── stores/{storeId}                         # name, type, address, lat/lng (Phase 2 maps)
  ├── purchases/{purchaseId}                   # storeId, purchasedAt, totalMinor, lineItems[], receiptPhotoIds[], linkedTxId?
  ├── photoBlobs/{photoId}                     # Immutable compressed <=150KB JPEG/WebP (ownerEntityType, ownerEntityId, mimeType, data bytes, byteSize)
  ├── priceHistory/{priceId}                   # ingredientId, storeId, unitPriceMinor, packQty, unit, purchasedAt
  ├── recipes/{recipeId}                       # title, servings, source ("USER"|"AI"), ingredients[], steps[]
  ├── preparedMeals/{mealId}                   # Leftovers: recipeId?, title, servingsInitial, servingsRemaining, zone (FRIDGE|FREEZER), foodCategory, cookedAt, recommendedEatBy, costPerServingMinor, nutritionPerServing?, status (AVAILABLE|EATEN|DISCARDED)
  ├── shoppingListConfig/active                # Single rolling list config: budgetCapMinor?, priceMode ("LOWEST"|"RECENT"), updatedAt
  ├── shoppingListItems/{itemId}               # ingredientId?, label, deficitQty, suggestedPackCount?, suggestedPackQty?, unit, estCostMinor, suggestedStoreId?, priority, checked
  ├── financeTransactions/{txId}               # Shared household budget (INCOME | EXPENSE, linkedPurchaseId?)
  ├── budgets/{budgetId}                       # Shared period/category caps (e.g., GROCERIES, OVERALL) (Phase 4)
  └── recurringItems/{recurringId}             # Expected shared income & upcoming fixed bills for forecasts (Phase 4)
```

### 3.2 Key Data Decisions
- **Multi-tenant access & Security Rules:** `households/{householdId}` stores a `memberIds` array (plus granular roles in `members/{userId}`). **Firestore Security Rules (`firestore.rules`)** check membership (`request.auth.uid in household.memberIds`), enforce `photoBlobs` size/MIME caps (`<= 160 KB` bytes, `image/jpeg` or `image/webp`), and enforce role permissions:
  - `VIEWER`: read-only access.
  - `MEMBER` (partner): **equal day-to-day control** (add, edit, and delete ingredients, stock batches, purchases, `photoBlobs`, recipes, and shopping lists).
  - `OWNER`: full day-to-day control plus managing invites, member removal, household settings (`name`, `currencyCode`, `monthlyGroceryBudgetMinor`, `budgetCycleStartDay`), and billing/plan.
  - **Invite lookup (`inviteLookup/{inviteCode}`):** Maps a plain 6-character code to `householdId` (`allow get: if isAuthenticated()`, `allow list: if false`, `OWNER` create/delete, immutable updates) so partners can redeem short codes or `https://semi.aktiadi.id/join/{code}` links without knowing `householdId`.
  - **Sole-`OWNER` exit rule:** The sole `OWNER` must transfer ownership to another member before leaving, or explicitly delete the Household.
- **Denormalized read summaries on `ingredients/{ingredientId}`:** To keep Firestore read costs low and avoid scanning all batches on every list render, cache key rollups on the canonical ingredient document:
  - `cachedTotalQty` (in base unit) or `stapleLevel` (`FULL` | `LOW` | `OUT`)
  - `nearestExpiry` (`LocalDate?`)
  - `bestKnownStoreId` & `bestKnownUnitPriceMinor`
  - `latestUnitPriceMinor` & `lastPurchasedAt`
- **Append-only stock deltas:** Every stock change writes an immutable `stockEvents/{eventId}` entry alongside an atomic `FieldValue.increment` / Firestore transaction update on the matching `stockBatches/{batchId}` and `ingredients/{ingredientId}`. This prevents offline or concurrent partner edits from silently clobbering counts.
- **Explicit Finance isolation:**
  - `users/{userId}/personalTransactions` holds strictly private income and personal spending (accessible only when `request.auth.uid == userId`).
  - `households/{householdId}/financeTransactions` holds shared household income/expenses, optionally linked to a grocery trip via `linkedPurchaseId`.
- **Commercialization hook:** `plan` (`FREE` | `PRO`) sits on `households/{householdId}` so future subscriptions naturally gate features without migrating user records.

---

## 4. Iterative Feature Roadmap (Phases 1 → 4)

| Phase | Goal | Key Capabilities |
| :--- | :--- | :--- |
| **Phase 1 (MVP)** | Validate daily closed-loop kitchen habit between partners | Auth (Email/Password on Android + iOS, Google Sign-In on Android) & neutral onboarding (currency picker + empty catalog); multi-household switcher + **deep-link (`semi://` custom scheme + Android App Links) & 6-char 7-day invites** (`OWNER`/`MEMBER`/`VIEWER`); 4-tab UI (`Home \| Fridge \| Recipes \| Shopping`); batch-aware Fridge/Freezer/Pantry stock (`Exact` with standard conversions + `Level`, optional expiry, `Needs Check` reconciliation badge, **manual item barcode & expiry-label photo capture** — no OCR yet); purchase logging (total price + qty/unit + optional pack count + **manual receipt/invoice photo capture** — no OCR yet) building a self-learning Price Book; user-authored recipes enforcing matching `UnitFamily` with local **Ready** / **Almost Ready** matching & *Cook This* FEFO deduction + **refrigerated leftovers (`preparedMeals`) with safe shelf-life defaults & next-day menu suggestions** + **lowest-hanging fruit nutrition & GGL per-serving estimate** (optional `nutritionPer100Unit`, Kemenkes G4-G1-L5/WHO badge); Monthly Groceries Budget tracker with configurable `budgetCycleStartDay` (1–28); **one active rolling Shopping List** defaulting to **lowest historical price** (toggle to *Most recent*), **smart pack-size round-up** (`ceil(deficit / usualPackSize)`), Trip Budget Cap (`Must-Have` / `Nice-to-Have` + live basket meter), & *Complete Shopping Trip*. |
| **Phase 2** | Store intelligence & automated capture | `StoreLocation` coordinates; Maps deep-links upgrading to embedded `expect/actual` map pins showing estimated basket cost per store; *Nearest* vs. *Cheapest* list sorting; **automated barcode decoding (with Open Food Facts nutrition auto-fill) & receipt/expiry OCR** (ML Kit / Apple Vision, building on Phase 1 photos); **bundled offline TKPI (Kemenkes RI) & USDA nutrition lookup**; custom per-ingredient unit density overrides; local on-device expiry reminders (no iOS APNs). |
| **Phase 3** | AI meal assistance & planning | Structured AI recipe generation (Gemini via Firebase AI Logic / Cloud Functions) grounded in live fridge stock + expiring items, routed directly through the deficit checker; weekly meal plan calendar aggregating multi-day ingredient requirements into one shopping trip. |
| **Phase 4** | Full Finance, Forecasting & SaaS commercialization | Decoupled income & general expense ledger (shared household + private personal scopes); category/envelope budgets; recurring income & fixed-bill **cash-flow forecasting**; **"Safe-to-Spend"** remaining balance & pre-purchase affordability check feeding remaining grocery budget into Shopping List; home-cooked vs. dining-out savings insights via `linkedPurchaseId`; subscription tier gating (`FREE`: 1 household / basic limits vs. `PRO`: multi-household cloud sync, family members, AI & OCR). |

---

## 5. MVP Detailed Feature Specifications & Core User Flows

### 5.1 Phase 1 Module Specifications

#### A. Household & Onboarding (`:feature:household`)
- **Capabilities:** Sign in via **Email/Password** (Android + iOS) or **Google Sign-In** (Android Credential Manager); neutral onboarding where the user chooses their household's `name`, `currencyCode` (supporting 0-decimal currencies like IDR/JPY and 2-decimal currencies like USD/EUR), and `budgetCycleStartDay` (`1`–`28`, defaults to `1`, e.g., payday `25`) and starts with a **clean empty catalog**; invite via **both a shareable deep link** (`https://semi.aktiadi.id/join/{inviteCode}` via Android App Links, plus `https://aktiadi.id/semi/join/{inviteCode}` web fallback linking to the `semi://join/{inviteCode}` custom scheme on direct-installed iOS) **and a 6-character invite code** (expires in 7 days, copy/share via WhatsApp/text); switch smoothly between multiple households.
- **Acceptance criteria:**
  - User A can create a household and invite User B (`MEMBER`) via deep link or 6-char code, granting equal day-to-day add/edit/delete control over stock, purchases, recipes, and shopping lists.
  - Only `OWNER` can manage invites, remove members, change household settings/monthly grocery budget/cycle day, or manage billing.
  - The sole `OWNER` must transfer ownership to another member before leaving, or explicitly delete the Household.
  - Revoking or removing a member immediately denies Firestore access on subsequent requests.

#### B. Batch-Aware Inventory (`:feature:inventory`)
- **Capabilities:** Organize ingredients across storage zones (`Fridge`, `Freezer`, `Pantry`). Support two tracking modes per ingredient:
  - **Exact Mode:** Tracked in normalized base units (`g`, `mL`, `pcs`) across individual `StockBatch` entries with **optional expiry date** (dated batches sort before undated in FEFO) and unit cost, with built-in standard conversions (`g` ↔ `kg`, `mL` ↔ `L`, `tsp = 5 mL`, `tbsp = 15 mL`, `cup = 240 mL`, `pcs`).
  - **Level Mode:** Lightweight `FULL` / `LOW` / `OUT` status for pantry staples (salt, cooking oil, soy sauce, spices).
- **Manual item photo capture (Phase 1, no OCR yet):** Snap and attach optional photos of each batch's **barcode** (`barcodePhotoId`) and **printed expiry date label** (`expiryPhotoId`), compressed to `<= 150 KB` JPEG/WebP and stored in Firestore `photoBlobs/{photoId}` (lazily fetched on tap) for quick visual reference and future Phase 2 OCR.
- **Actions:** Quick `-` deducts from the earliest-expiring batch (FEFO) and quick `+` adds to the newest batch (tapping into Batches edits individual ones); mark batch expired/wasted (`-WASTE`); filter by zone or expiring-soon window; low-stock thresholds.
- **Offline negative stock reconciliation:** If concurrent offline deductions exceed remaining stock, clamp displayed stock at `0` and show a subtle **`Needs Check`** badge (`needsReconciliation = true`) until someone confirms the actual remaining amount, while preserving the true delta trail in `stockEvents`.
- **Acceptance criteria:**
  - Two milk cartons bought on different dates remain separate batches with independent expiry dates and optional photos.
  - Viewing the inventory list shows total quantity (or staple level), nearest expiry badge, low-stock indicator, and `Needs Check` badge when reconciliation is needed.

#### C. Purchase Logging & Price Book (`:feature:inventory`)
- **Capabilities:** Log a grocery trip (store name, date, line items). Each line item captures **total price paid + quantity & unit** (auto-computing `unitCostMinor`) plus an **optional pack count** (e.g., `2 × 1 L`) that creates combined or separate batches and records `usualPackQty`/`usualPackUnit` for smart rounding, plus an optional **Tax-exempt / tax included** toggle. Users can apply a **purchase-wide tax** (`None`, `% Rate` with quick `8%` / `10%` / `11%` presets or custom `%`, or `Fixed Amount` from the receipt bottom); `PurchaseTaxCalculator` allocates tax proportionally across taxable items using largest-remainder (Hamilton) rounding so saved post-tax `totalPriceMinor` values sum **exactly** to `subtotal + tax` with zero `firestore.rules` or schema changes (and `loadForEdit` resets tax mode to `NONE` to avoid double-taxing). Optionally attach **manual receipt/invoice photos** (`receiptPhotoIds`) compressed to `<= 150 KB` JPEG/WebP and stored in Firestore `photoBlobs/{photoId}` (no OCR/auto-detection yet).
- **System effects (atomic write):**
  1. Creates a `Purchase` document with line items and optional receipt photo references.
  2. Creates corresponding `StockBatch` records (auto-calculating `unitCostMinor` and pre-filling default storage zone + optional expiry date).
  3. Appends `priceHistory` records and refreshes denormalized `bestKnownStoreId`, `bestKnownUnitPriceMinor`, `latestUnitPriceMinor`, and `usualPackQty`/`usualPackUnit` on each `Ingredient`.
  4. Writes `+BUY` entries to `stockEvents`.
- **Acceptance criteria:**
  - Logging a purchase once updates inventory AND price history—no duplicate entry needed.
  - Receipt photos compress and sync via Firestore offline persistence alongside the purchase record.
  - If a store was never logged before, it is created inline without leaving the purchase flow.

#### D. Local Recipe Matching & Cooking (`:feature:recipes`)
- **Capabilities:** Create/edit personal recipes (starting from a clean empty catalog). Enforce the **same `UnitFamily` (`MASS`, `VOLUME`, `COUNT`)** when linking an `Exact`-mode ingredient to a recipe. Each recipe specifies servings, instructions, and required ingredients (optional flag for garnishes).
- **Instant matcher output:**
  - **Ready to Cook (100% available):** Sorted first by count/urgency of expiring-soon ingredients used.
  - **Almost Ready (1–3 missing/short items):** Counts partial stock toward availability and displays the exact missing deficit (`required − available`), rounded-up purchase suggestion if a usual pack size exists, estimated purchase cost (defaulting to **lowest historical unit price**), and suggested store.
  - **Need More (>3 missing):** Collapsed or lower-ranked with one-tap *"Add missing to shopping list"*.
- ***Cook This* flow:**
  - Lets user adjust servings (scales ingredient amounts proportionally using built-in standard unit conversions).
  - Deducts stock across batches using **FEFO** (*First Expired, First Out*; dated batches before undated), writing `-COOK` events to `stockEvents`.
  - Calculates and displays real **cost per serving** based on consumed batches' `unitCostMinor`.
- **Leftovers & Next-Day Menu Suggestions (`preparedMeals`):**
  - At the end of *Cook This*, an optional prompt *"Save leftovers to Fridge/Freezer?"* creates a `preparedMeals/{mealId}` record carrying real `costPerServingMinor`, `servingsInitial`/`servingsRemaining`, `zone` (`FRIDGE` | `FREEZER`), `foodCategory`, `cookedAt`, and an auto-filled (user-editable) `recommendedEatBy`.
  - The next day, active refrigerated leftovers automatically surface at the top of **Home** and **Recipes** as **"Eat Leftovers First / Next-Day Menu Suggestions"**, sorted by earliest `recommendedEatBy`, with freshness badges (`Safe`, `Eat Today`, `Past Safe Window`) and one-tap **Mark Eaten** (decrements servings) or **Discard** (logs waste cost).
- **Safe Cooked-Food Storage Guidelines (USDA / FoodSafety.gov defaults, Fridge `≤ 4°C`, user-editable):**

| Cooked Food Category | Safe Window | Auto-Fill Default |
| :--- | :--- | :--- |
| Cooked seafood / fish | 1–2 days | `+2 days` |
| Cooked eggs, creamy sauces, or coconut-milk (*santan*) dishes | 2–3 days | `+2 days` |
| Cooked rice / pasta / noodles | 1–3 days | `+2 days` |
| Cooked meat, poultry, stir-fries, soups, stews & general dishes | 3–4 days | `+3 days` |
| Freezer (`FREEZER` zone) | 2–3 months *(quality)* | `+60 days` |

  *Handling reminder:* Refrigerate within **2 hours** of cooking (`≤ 1 hour` in hot `> 32°C` kitchens), reheat thoroughly (`74°C`), and treat dates as general food-safety guidance (items past `recommendedEatBy` display a discard warning).
- **Nutrition & GGL Estimate (Lowest-Hanging Fruit in Phase 1):**
  - Ingredients carry an optional `nutritionPer100Unit?` (`kcal`, `sugarGrams`, `sodiumMg`, `fatGrams`, `proteinGrams`, `carbsGrams`) with zero mandatory entry friction.
  - Recipe Detail, *Cook This*, and `preparedMeals` automatically compute per-serving nutrition (`Σ (qtyInBaseUnit / 100 × nutritionPer100Unit) ÷ servings`), including `Level`-mode seasonings (`1 sdt garam`, `2 sdm kecap`) when a recipe specifies a quantity.
  - Displays a **Kemenkes RI G4-G1-L5 & WHO daily-limit badge** (`Green` Safe / `Yellow` Moderate / `Red` High, e.g., `>30%` daily sugar or sodium limit in one serving) plus an honest partial-estimate indicator (`Estimated from X of Y ingredients`) and a brief general-guidance (non-medical) disclaimer:

| Nutrient | Adult Daily Limit (Kemenkes RI G4-G1-L5 / WHO) | Phase 1 Per-Serving Check |
| :--- | :--- | :--- |
| **Calories (AKG)** | ~`2,000–2,150 kcal/day` | `kcal / serving` + `% AKG` |
| **Sugar (G4)** | Max `50 g/day` *(WHO target `< 25 g`)* | Green / Yellow / Red badge |
| **Salt / Sodium (G1)** | Max `5 g salt/day` (`2,000 mg sodium`) | High-sodium flag if `> 30%` daily limit |
| **Total Fat (L5)** | Max `67 g/day` | Optional alongside protein & carbs |

  *(Phase 2/3 adds bundled offline TKPI & USDA lookup + Open Food Facts barcode auto-fill + daily intake log.)*
- **Acceptance criteria:**
  - Level-mode pantry staples marked `FULL` or `LOW` satisfy recipe availability checks without requiring gram math; `OUT` flags them as missing.
  - Insufficient stock gracefully warns before deduction and never silently displays negative totals.
  - `match /preparedMeals/{mealId}` and `nutritionPer100Unit` are deployed and enforced in `firestore.rules`.

#### E. Smart Shopping List & Phase 1 Grocery Budgeting (`:feature:shopping` & Home)
- **Lifecycle:** **One active rolling Shopping List** per household (`shoppingListConfig/active` + `shoppingListItems/{itemId}`), grouped by **Suggested Store** or **Category**.
- **Capabilities:** Auto-populate items from:
  - Missing recipe deficits (*"Add missing ingredients"*).
  - Low-stock / `OUT` inventory alerts (*"Restock suggestions"*).
  - Manual free-text or canonical ingredient quick adds.
- **Smart pack-size round-up (Phase 1):** When an ingredient has a recorded usual/last pack size (e.g., `1 L` milk carton) and the missing deficit is smaller than or not a multiple of that pack size, **round up (`ceil`) to the next purchasable pack count** (e.g., missing `350 mL` milk → suggests **`1 × 1 L` carton**, displaying `"Need 350 mL"` as a subtitle and pricing the full pack). Falls back to exact deficit when no pack size is known.
- **Cost & store guidance:** Each canonical item defaults to **`estimatedCostMinor` from the lowest historical unit price** and its cheapest `suggestedStoreName`, with a **toggle to "Most recent price"** right on the Shopping List.
- **Phase 1 Budgeting (both Monthly & Per-Trip):**
  - **Monthly Groceries Budget Tracker (Home tab):** `OWNER` sets `monthlyGroceryBudgetMinor` and `budgetCycleStartDay` (`1`–`28`, default `1`, clean reset each cycle with no rollover in Phase 1). Home displays `sum(purchases.totalMinor)` for the active cycle against the target.
  - **Trip Budget Cap (Shopping List):** Optional `budgetCapMinor` (*"Money available for this trip"*) with a live **Estimated Basket vs. Cap** meter showing `Remaining` or `Over by X`.
  - Each item carries a `priority` (`MUST_HAVE` | `NICE_TO_HAVE`). When the estimated basket exceeds the cap, *"Fit to Budget"* previews deferring `NICE_TO_HAVE` items, trimming quantities, or switching stores.
- ***Complete Shopping Trip* flow:** Checking items off and tapping *Complete Trip* converts **only checked items** into a pre-filled draft `Purchase` (editable prices/expiry/store/receipt photo) while keeping **unchecked items** on the rolling list for the next store or trip. Saving tops up `StockBatch`es, updates `priceHistory`, and updates the Monthly Groceries Budget total.
- **Acceptance criteria:**
  - Two household members viewing the same shopping list see checkoffs sync in real time.
  - Items with no prior price history cleanly display *"No price yet"* and omit themselves from the known-subtotal while marking the estimate as partial (never falsely showing green *"Under Budget"* when unpriced items remain).

#### G. Phase 1 Navigation & Screen Map (4-Tab Bottom Bar)
| Tab | Primary Focus & Key Actions |
| :--- | :--- |
| **Home** | **Leftovers / Next-Day Menu Suggestions**, expiring-soon alerts, **Monthly Groceries Budget** progress bar, quick actions (*Log Purchase*, *Cook Now*), and Household switcher in top bar. |
| **Fridge** | Zone tabs (`All` / `Fridge` / `Freezer` / `Pantry`), batch expiry badges, `Exact` & `Level` modes, quick `+/-` and waste logging. |
| **Recipes** | **Leftovers (Eat First)**, *Ready to Cook* (expiring first) & *Almost Ready* (1–3 missing items with lowest-price deficit cost), recipe CRUD, and *Cook This* FEFO flow. |
| **Shopping** | Active list with *Lowest / Most Recent* price toggle, *By Store / By Category* grouping, Trip Budget Cap + `Must-Have` / `Nice-to-Have` meter, and *Complete Shopping Trip*. |

#### F. Finance, Budgeting & Cash-Flow Forecasting (`:feature:finance` — Phase 4 Preview)
Kept decoupled from daily fridge screens while sharing a thin budget bridge into Shopping List:
- **"Safe-to-Spend" formula (per period, for Household or Personal scope):**  
  `Available to Spend = Starting Balance / Recorded Income − Actual Expenses − Upcoming Fixed Bills (Recurring) − Remaining Unspent Category Budgets`
- **Pre-purchase affordability check:** Enter any prospective expense amount before buying to preview its impact on remaining period cash and whether it cuts into reserved bills or grocery funds.
- **Budget-to-Basket bridge:** Automatically pre-fills the Shopping List's `budgetCapMinor` from the remaining `GROCERIES` envelope (with manual override still allowed).
- **Thin integration preserved:** `financeTransactions` receives only summary grocery totals via `linkedPurchaseId`, keeping ingredient line items inside `:feature:inventory`.

### 5.2 Core MVP Closed-Loop Kitchen Flow

```mermaid
flowchart LR
    BUY["Log Purchase / Complete Shop"] --> BATCH["Create Stock Batches (FEFO)"]
    BUY --> PRICE["Update Price Book (Store + Unit Cost)"]
    BATCH --> MATCH["Local Recipe Matcher"]
    MATCH --> READY["Ready to Cook (Expiring First)"]
    MATCH --> ALMOST["Almost Ready (1-3 Missing Items)"]
    READY --> COOK["Cook This (FEFO Deduct + Cost/Serving)"]
    COOK --> BATCH
    ALMOST --> LIST["Shopping List (Est. Cost + Suggested Store)"]
    BATCH -->|"Low Stock Alert"| LIST
    PRICE --> LIST
    CAP["Trip Budget Cap / Remaining Grocery Budget"] --> LIST
    LIST -->|"Complete Shopping Trip"| BUY
```

### 5.3 Multi-User Real-Time Household Sync Flow

```mermaid
sequenceDiagram
    actor A as "Partner A (Phone A)"
    participant FS as "Cloud Firestore (Offline + Sync)"
    actor B as "Partner B (Phone B)"

    A->>FS: "Create Household & generate invite code"
    A-->>B: "Share invite link / code"
    B->>FS: "Join Household as MEMBER"
    Note over A,B: "Both subscribe to households/{householdId}"
    A->>A: "Offline in market: log purchase & check off list"
    A->>FS: "Reconnect: flush queued stockEvents, batches, priceHistory"
    FS-->>B: "Realtime listener pushes updated Fridge & Shopping List"
    B->>FS: "Tap Cook This (append -qty stockEvent)"
    FS-->>A: "Realtime listener updates remaining stock counts"
```

---

## 6. Areas Marked for Improvement (`[IMPROVE]` Backlog)

The following technical and UX risks are explicitly flagged for deeper refinement before or during Phase 1/2 build-out:

- **`[IMPROVE-1]` Culinary-to-Purchase Unit Conversions**  
  Recipes frequently use `tbsp`, `tsp`, `cup`, or `bunch`, while groceries are purchased in `kg`, `L`, or `pack`. Needs a deterministic conversion layer for standard volume/weight pairs plus per-ingredient custom density/pack overrides (e.g., `1 bunch scallion ≈ 100 g`).
- **`[IMPROVE-2]` Firestore Denormalization Consistency**  
  Caching `cachedTotalQty`, `nearestExpiry`, and `bestKnownUnitPriceMinor` on `ingredients/{id}` reduces read costs, but partial client failures can cause drift. Decide between strict client-side Firestore transactions (MVP) and authoritative Cloud Function recalculation triggers (Phase 2+) with an occasional reconciliation check.
- **`[IMPROVE-3]` Local SQLite Analytical Cache / Backend Escape Hatch**  
  Firestore is great for live household sync, but complex multi-month price trends, cross-store basket optimization, and large recipe catalogs can inflate NoSQL read costs at SaaS scale. Keep `:core:domain` repository interfaces clean so a local SQLite analytical index or Postgres/Supabase backend can slot in later if metrics demand it.
- **`[IMPROVE-4]` Offline Concurrent Stock Edit Conflict Handling**  
  Metadata edits (recipe names, store addresses) follow Last-Write-Wins, which can be sensitive to skewed device clocks. Quantity changes must strictly use append-only `stockEvents` + `FieldValue.increment` (never writing computed absolute totals from stale offline state) so concurrent edits merge safely. Define a clear UX for resolving a batch pushed negative after two offline deductions.
- **`[IMPROVE-5]` Cold-Start Onboarding & Catalog Bootstrapping**  
  On Day 1, a household has zero price history and zero recipes, which weakens store/cost recommendations. Design a localized, opt-in starter pack (common ingredients with default zones, base units, typical shelf life, and 5–10 staple recipes) so the Closed Loop demonstrates value within the first 2 minutes.
- **`[IMPROVE-6]` Multi-Currency Formatting & Integer Minor-Unit Precision**  
  Not all currencies use two decimal places (e.g., **IDR** / **JPY** use 0 decimals, while **USD** / **EUR** use 2). Lock down a `CurrencySpec` table inside `:core:model` early so `unitCostMinor` math, rounding, and UI formatting never silently divide or multiply by 100 incorrectly.
- **`[IMPROVE-7]` Budget Estimate Honesty with Unpriced Items**  
  If a shopping list mixes priced items with brand-new unpriced ingredients, comparing only the known subtotal against `budgetCapMinor` can mislead shoppers into thinking they're under budget. Always surface a partial-estimate indicator (`Known subtotal + N unpriced items`) and let users type a quick rough estimate before heading to the store.
- **`[IMPROVE-8]` Spark Quota Hygiene & Future Object-Storage Migration**  
  Compressing receipt, barcode, and expiry photos to `<= 150 KB` in Firestore `photoBlobs` keeps Phase 1 100% free on Spark (~7,000 photos per 1 GiB), but blobs must be fetched lazily on tap (never in list listeners) and deleted when parent purchases/batches are removed. Keeping `PhotoStorage` behind `:core:domain` lets SEMI migrate to Firebase Storage / R2 later with zero UI changes.

---

## 7. Suggested Additional Features (High-Leverage Value-Adds)

Optional enhancements to pull into Phases 2–4 once the MVP loop is proven in daily use:

1. **Food Waste & Savings Score:** Track the monetary value of expired/wasted batches vs. estimated savings from cooking at home instead of dining out (calculated directly from `unitCostMinor` on `-WASTE` vs. `-COOK` events).
2. **Expiry-First "Rescue Meal" Prompt:** Afternoon local on-device reminder highlighting ingredients expiring within 48 hours paired with one tap to open a matching recipe (no iOS APNs).
3. **Price Inflation & Deal Radar:** Compare each newly logged purchase unit price against that ingredient's rolling historical average and flag deals or spikes (e.g., `>15%` below or above normal).
4. **Live Co-Shopping Mode:** Focused full-screen supermarket view with large check targets, instant aisle/category progress, and live checkoff sync so two partners can split aisles simultaneously without buying duplicates.
5. **Voice / Natural-Language Quick Add:** Paste or dictate messy notes (e.g., *"2L milk 35k, 1 dozen eggs 30k at IndoMart"*) and parse them into draft `Purchase` line items for one-tap review and confirmation.

*(Note: **Smart Pack-Size Rounding** was promoted into Phase 1 in Draft v0.3; **Leftovers & Next-Day Menu Suggestions** with safe cooked-food storage guidelines was promoted into Phase 1 after Draft v0.4.)*

---

## 8. Resolved Decisions & Next Design Pass

**Resolved in Draft v0.2:**
- **Onboarding:** Neutral currency selection + clean empty catalog (no pre-seeded starter packs).
- **Auth:** Email/Password (Android + iOS, with password reset) and Google Sign-In (Android Credential Manager); iOS & watchOS permanently target free-Apple-ID direct Xcode install only (no paid Apple Developer Team ID, App Store Connect, Sign in with Apple, App Groups, APNs, or iOS Universal Links).
- **Partner Permissions (`MEMBER`):** Equal day-to-day add/edit/delete control; `OWNER` retains invites, member removal, household settings/monthly grocery budget, and billing.
- **Phase 1 Budgeting:** Both **Monthly Groceries Budget tracker** (Home tab) and **Trip Budget Cap + `MUST_HAVE`/`NICE_TO_HAVE`** (Shopping List); full income & recurring-bill forecasting in Phase 4.
- **Unit Conversions:** Built-in standard conversions (`g/kg`, `mL/L`, `tsp=5mL`, `tbsp=15mL`, `cup=240mL`, `pcs`) in Phase 1; custom per-ingredient density overrides in Phase 2.
- **Price Book Mode:** Default to **lowest historical unit price** with a toggle to **most recent price**.
- **Navigation:** 4-tab bottom bar (`Home | Fridge | Recipes | Shopping`).

**Resolved in Draft v0.3 (`/grill-me` & Follow-Up):**
- **Purchase Entry & Receipt Photos:** Total price paid + qty/unit (optional pack count creating combined/separate batches) + manual **receipt/invoice photo attachments** (Firestore `photoBlobs <= 150 KB`, Spark-compatible, no OCR yet).
- **Expiry, Quick `+/-` & Item Photos:** Optional expiry dates (dated before undated in FEFO); quick `-` (FEFO) / `+` (newest batch); manual **barcode & expiry-label photo capture** per batch (Firestore `photoBlobs <= 150 KB`, Spark-compatible, no OCR yet).
- **Offline Negative Stock:** Clamp displayed stock at `0` with a **`Needs Check`** badge (`needsReconciliation = true`) while preserving true deltas in `stockEvents`.
- **Recipe Unit Families & Pack-Size Rounding:** Enforce matching `UnitFamily` (`MASS`/`VOLUME`/`COUNT`); partial stock counts toward *Almost Ready*; Shopping List rounds deficits up (`ceil`) to the usual pack size (e.g., missing `350 mL` milk → `1 × 1 L` carton with `"Need 350 mL"` subtitle).
- **Shopping List Lifecycle:** One active rolling list per household; *Complete Shopping Trip* converts only **checked** items and leaves unchecked items on the list.
- **Budget Cycle:** Configurable `budgetCycleStartDay` (`1`–`28`, default `1`, clean monthly reset with no rollover in Phase 1).
- **Invites & Sole-`OWNER` Exit:** Shareable **deep link** (`https://semi.aktiadi.id/join/{code}` + `https://aktiadi.id/semi/join/{code}` + `semi://join/{code}`) alongside a 6-character 7-day code; sole `OWNER` must transfer ownership before leaving or delete the Household.

**Resolved in Draft v0.4 (KMP Architecture `/grill-me`):**
- **Project Config:** `id.aktiadi.semi`, Android `minSdk 26` / `targetSdk 37`, iOS `15.0+` via SPM `firebase-ios-sdk` + `iosApp` Xcode project, 9-module Gradle graph (`gradle/libs.versions.toml`) with `:core:ui`.
- **App Architecture:** Strict MVI (`MviViewModel`, `StateFlow`, sealed `UiIntent`, pure `Reducer`, `Channel<UiEffect>`), JetBrains Compose Navigation (`@Serializable` routes), Koin DI, typed `AppResult<T>`/`AppError`, thin `expect/actual` native photo/deep-link bridges in `:core:ui`, Hybrid `SessionManager` (`flatMapLatest` on `activeHouseholdId`), and `WriteBatch` + `FieldValue.increment` for offline kitchen mutations (online-required for invite redemption & ownership transfer).
- **Tooling:** `kotlin.test` + `kotlinx-coroutines-test` unit tests (`:core:model`, `:core:domain`), Auth + Firestore Emulators in `firebase.json`, and GitHub Actions CI.

**Resolved in Draft v0.5 (`SEMI-6` Scaffold & Independent Code Review):**
- **10-Module Scaffold Complete:** Implemented `:androidApp`, `:composeApp`, `:core:model`, `:core:domain`, `:core:data-firebase`, `:core:ui`, `:feature:household`, `:feature:inventory`, `:feature:recipes`, `:feature:shopping`, `build-logic/` convention plugins, and `iosApp/` SPM Xcode project (`ENABLE_USER_SCRIPT_SANDBOXING = NO`).
- **Verified Dec 2026 Stack:** `Gradle 9.9.4`, `AGP 9.5.3` (`compileSdk 37.2`), `Kotlin 2.5.0`, `Compose Multiplatform 1.13.0` (Fresh Kitchen theme), `GitLive Firebase 3.0.0`, `Koin BOM 4.2.2`, `JetBrains Navigation 2.10.0`, `Lifecycle 2.11.0`, `Coroutines 1.11.0`, `Serialization 1.13.0`, `Datetime 0.9.1`.
- **Hardening & Verification:** Independent code review completed with all 24 findings resolved (`NativePhotoBlobStore` native `Blob`, `CancellationException` rethrow, thread-safe `FirebaseInitializer` with debug emulator auto-connect, `SemiApplication`/`initSemiIos()` Koin bootstrap, `<= 1600px` image downscaling + `recycle()`, `ULong` money formatting, FEFO unit conversions, duplicate recipe aggregation, nullable `GglBadge?`, `FoodSafetyGuidelines` `PANTRY` guard, `PackSizeCalculator` epsilon/`NaN` guards). Verified with `25/25` passing unit tests, Android debug APK build, and iOS Kotlin/Native compilation.
- **Knowledge Base:** Operational runbook and platform gotchas captured in [`docs/knowledge-base.md`](knowledge-base.md).

**Resolved in Draft v0.6 (`SEMI-7` Auth, Onboarding, Multi-Household & 3-Round Code Review):**
- **Auth Providers:** Email/Password (Android + iOS + Emulators) + **Android Google Sign-In** (Credential Manager, dynamic `default_web_client_id`, `res/raw/keep.xml` for R8). Paid Apple Developer Program capabilities (Sign in with Apple, App Groups, APNs, Universal Links, App Store Connect) are permanently out of scope because iOS/watchOS are installed directly via Xcode with a free personal Apple ID.
- **Invite Lookup & Security Rules:** Top-level `inviteLookup/{inviteCode}` (single-doc `get` only, `list: false`, `expiresAt > request.time` & `getAfter` check, `inviteCode` immutable on `members` update) deployed to Cloud Firestore.
- **Deep Link Domain:** Primary shareable link **`https://semi.aktiadi.id/join/{code}`** (split `android:autoVerify="true"` filters per host, plus `https://aktiadi.id/semi/join/{code}` and `semi://join/{code}` fallback, ASCII-only validation).
- **UI & Hardening:** `AuthScreen`, `OnboardingScreen` (neutral Create Home / Join via 6-char code), `HomeScreen` Switcher pill (`ModalBottomSheet`) + Settings gear opening `ManageHomeScreen` (settings, invites Copy/Share/Revoke, members Remove/Transfer Ownership, Sign Out/Leave/Delete), `SemiApp()` Auth/Household gate, currency-aware `CurrencySpec.parseMajorToMinor`/`formatMinorForInput`, and 3 rounds of independent code review completed (`36/36` unit tests passing, Android debug APK built, iOS Kotlin/Native compiled).

**Resolved in v1.0 (Phase 1 MVP Complete — `SEMI-8`..`SEMI-19` & Repo Hardening):**
- **Epics `SEMI-2`–`SEMI-5` Shipped:**
  - **Inventory (`:feature:inventory`):** Ingredient catalog (`Exact` and `Level` modes), storage zones (`FRIDGE`/`FREEZER`/`PANTRY`), `StockBatch` expiry tracking, quick `+/-`, waste logging, reconciliation (`Needs Check`), batch photos (`<= 150 KB` native `Blob`), and optional `nutritionPer100Unit`.
  - **Purchase Logger & Price Book (`:feature:shopping` / `:feature:inventory`):** Fast receipt logging, inline store/ingredient creation, combined or split packs, up to 5 receipt photos, self-learning Price Book, and live Home cycle spend.
  - **Recipes, Leftovers & Nutrition (`:feature:recipes`):** Recipe CRUD, live Ready/Almost-Ready expiring-first matcher, *Cook This* FEFO deduction, `preparedMeals` leftovers with food-safety defaults & next-day menu suggestions, and optional Kemenkes RI G4-G1-L5 / WHO GGL badges.
  - **Rolling Shopping List & Trip Budgets (`:feature:shopping`):** Auto-sync low stock & recipe deficits, smart pack-size round-up, `Lowest Price`/`Most Recent` estimates, `By Store`/`By Category` grouping, Home monthly budget progress bar, Trip Budget Cap + *Fit to Budget* deferral preview, and *Complete Shopping Trip*.
- **Repo Hardening & CI:** Kover `0.9.11` (`87.3%` line / `57.1%` branch, `86%` gate; `209+` unit tests), Detekt `2.0.0-alpha.8` (all modules), R8 release minification with dynamic CI `versionCode` (`base * 10` phone / `base * 10 + 1` Wear), automated Firestore Security Rules emulator test suite (`24/24` tests on `firebase-tools@16.0.1`), GitHub `main-linear-ci` ruleset + Dependabot + `MIT` license + `SECURITY.md`, screen/ViewModel/sheet splits, shared `DateAndTextHelpers`, and **JDK 25 LTS** upgrade (`jvmToolchain(25)`, `JavaVersion.VERSION_25`).

**Resolved in v1.1 (`SEMI-20` — Global Canonical Ingredients & Form Identity):**
- **Hybrid Link Architecture:** Added top-level `globalIngredients/{canonicalId}` for shared multilingual canonical identity (`baseConcept + form`) while keeping `households/{householdId}/ingredients/{id}` for household-specific stock, batches, pricing, usual pack sizes, and preferred display labels (`canonicalIngredientId`, `form`).
- **Fixed 12-Value `IngredientForm` Enum:** `FRESH_WHOLE`, `FRESH_CUT`, `GROUND_MINCED`, `DRIED`, `POWDER`, `PASTE_PUREE`, `LIQUID`, `FROZEN`, `CANNED_JARRED`, `COOKED_FRIED`, `FERMENTED`, `OTHER`. Auto-detected from EN/ID/JP names alongside category defaults in `IngredientFormFields`.
- **Offline-First Starter Catalog (Spark Plan):** Bundled curated ~160-item EN/ID/JP `CanonicalIngredientCatalog` in `:core:model` (zero Firestore reads) overlaid with `globalIngredients` (`limit(200)` initial cache, `limit(25)` `searchTokens array-contains` search).
- **Security & UX:** Authenticated `read`/`create`, author `update` (immutable `baseConcept`, `form`, `baseUnit`, `unitFamily`, `createdBy`, `createdAt`), non-author append-only `aliases`/`searchTokens`, no hard deletes. Duplicate active `canonicalIngredientId` guard per household, live Global Match link/switch-form chips, one-tap Fridge Auto-Link banner, and `canonicalIngredientId` propagation through `ShoppingListItem`.

**Resolved in v1.2 (`SEMI-21` — Global Recipes, Dish Family Variant Grouping & Cross-Language Matching):**
- **Two-Level Dish Family & Variants:** Added top-level `recipeGroups/{groupId}` (shared dish family with EN/ID/JP `aliases`) and `globalRecipes/{recipeId}` (`scope = GLOBAL`, `groupId`, optional `variantLabel`, `createdBy`), keeping `households/{householdId}/recipes/{recipeId}` for optional **Private (Household only)** recipes.
- **Cross-Language Fridge Matching & Cooking:** `CalculateRecipeMatchUseCase`, `ComputeRecipeNutritionUseCase`, `ShoppingListPlannerUseCase`, and `FirestoreInventoryRepository.cookRecipe` resolve ingredients by `canonicalIngredientId` first (strictly honoring `IngredientForm`), falling back to household `ingredientId` for legacy recipes. Optional ingredient checkboxes use `canonical:<cid>` keys so global recipes work across languages and households.
- **Author Ownership & Atomic Creation:** `firestore.rules` enforces `request.time` timestamps, `existsAfter` batch guards linking new `recipeGroups` + first variant atomically, author-only updates/soft-deletes on `globalRecipes`, append-only group `aliases` for non-authors, and `delete: false`. Composite index `globalRecipes` (`groupId ASC, updatedAt DESC`) deployed in `firestore.indexes.json`.
- **UI & Similarity UX:** Collapsed `DishGroupCard` showing the best-matching variant + `"N variants"` / `"Private"` badges, `ALL / GLOBAL / PRIVATE` scope filter, multilingual alias search, Detail Variant Switcher + **Fork as Variant** + **Publish to Global**, and live **Similar Dish** suggestions via pure-Kotlin `RecipeSimilarityMatcher`.

**Resolved in v1.3 (`SEMI-22` — Home Screen Quick-Subtract Widgets & iOS App Intents):**
- **Free Apple ID Compatible Split:** Shipped **Android Jetpack Glance `1.2.0`** compact list widget (`QuickSubtractWidget`) and **iOS App Intents / Shortcuts** (`QuickSubtractStockIntent`, `UndoLastStockSubtractIntent`, `SemiAppShortcuts` inside `iOSApp.swift`) — avoiding paid Apple Developer Program App Groups while enabling one-tap stock updates on both platforms.
- **Pinned-First Device-Local Snapshot:** Added `WidgetStockItem`, `WidgetLastAction`, `WidgetStockSnapshot`, and `WidgetStockSelector` (`:core:model`) plus `WidgetSnapshotStore` / `WidgetStockActionRunner` (`:core:domain`) and `expect/actual WidgetStockBridge` (`:core:ui`, `SharedPreferences` on Android / `NSUserDefaults` on iOS; zero Firestore schema or rules changes). Shows pinned items first (Star button + `Pinned` chip in Fridge & Ingredient Detail), auto-falling back to active in-stock / expiring-soon items (max 6).
- **Optimistic Updates, Undo & Lock Policy:** One-tap `−` (`EXACT` items via `quickAdjustStepBaseQty`) or `→ Low` / `→ Out` (`LEVEL` staples), 1-tap **Undo** bar with rollback on failure, read-only rendering for `VIEWER`, sign-out cache clear, and direct updates even when Biometric App Lock is enabled. Zero-PII telemetry (`widget_quick_subtract`, `widget_quick_undo`, `widget_pin_toggled`).

**Resolved in v1.4 (`SEMI-23` — App Theme Selector: Auto / Light / Dark):**
- **Theme Modes & Persistence:** Added `ThemeMode` (`AUTO`, `LIGHT`, `DARK`) in `:core:model` and `expect/actual ThemePreferences` + reactive `ThemeController` in `:core:ui` (`SharedPreferences` on Android / `NSUserDefaults` on iOS, defaulting to `AUTO`).
- **System Bar Contrast:** `MainActivity` dynamically re-applies `enableEdgeToEdge` `SystemBarStyle` on `ThemeMode` changes and `onConfigurationChanged`; iOS updates connected `UIWindow.overrideUserInterfaceStyle` on the main thread so status bars and native sheets stay legible.
- **UI & Telemetry:** Added **Appearance** card (`SingleChoiceSegmentedButtonRow`: `Auto | Light | Dark`) inside `ManageHomeScreen` logging zero-PII `theme_mode_changed`.

**Resolved in v1.5 (`SEMI-38` — Active Open Container + Unopened Backups for `LEVEL`-Mode Staples):**
- **Container Semantics:** `Full / Low / Out` tracks the currently open container (earliest-expiry active `StockBatch`, FEFO order), while additional active containers are unopened backups (`activeBatchCount`, `unopenedBackupCount = (activeBatchCount - 1).coerceAtLeast(0)` when `stapleLevel != OUT`).
- **Auto-Open on `Out` & Exact Undo:** Marking `Out` while backups exist atomically finishes (soft-deletes) the oldest container, deletes unreferenced `photoBlobs` (clearing deleted photo refs while keeping `remainingQty` for Undo), logs `-ADJUST`, and auto-opens the next backup as `Full`. Marking `Out` on the last container finishes it cleanly (`activeBatchCount = 0`, `cachedTotalQty = 0.0`, `stapleLevel = OUT`). `restoreStapleContainer` reverses the container finish atomically.
- **Purchase, Shopping & Matching:** `LEVEL` packs in Log Purchase always split into separate container batches; buying/adding backups preserves the open container's `FULL`/`LOW` level; Shopping List & low-stock triggers fire only when `unopenedBackupCount == 0`; Recipe Matcher treats `LEVEL` staples with backups as available.
- **All Surfaces:** Displays recorded quantity and `+N backup(s)` across Fridge, Ingredient Detail (with Containers list & `+` Add Container FAB), Recipe Detail, Android Glance Widget, iOS AppIntents, Wear OS, and `SEMIWatch` (backwards-compatible `decodeIfPresent`). Added optional `activeBatchCount` (`isOptionalIntMin(data, 'activeBatchCount', 0)`) to `firestore.rules` (**25/25** emulator tests).

**Resolved in v1.6 (`SEMI-39` — Merge 2 Ingredients):**
- **Trigger & UX:** Added a `Merge` action in Ingredient Detail (searchable same-`UnitFamily` partner picker, Keep vs. Merge & remove preview card with `Swap`, live counts, tracking-mode conversion notice, and confirm button) plus a subtle dismissible **Possible duplicates** hint card in Fridge (`canonicalIngredientId`, normalized exact/plural, Levenshtein typo, and KMP-safe CJK/Kana token overlap).
- **Atomic Re-parenting (Zero `firestore.rules` Changes):** Re-parents `stockBatches` (photos kept intact), `priceHistory` (`ingredientId` only — no `updatedAt`), active `purchases` (`lineItems`), active household `recipes` only (never `globalRecipes`), and `shoppingListItems` (`MUST_HAVE` priority and compatible unchecked deficits/pack counts merged), updates the kept target's totals/price summary/`stapleLevel`/missing metadata, writes an `ADJUST` audit `stockEvents` doc, and soft-deletes the source ingredient as the very last op in `<= 450`-op chunks. Transfers pinned widget ID and logs non-PII `ingredient_merged`. Does **not** mutate `globalIngredients` aliases.

**Resolved in v1.7 (`SEMI-40` — `LEVEL` Container Controls: Adjust, Split, Multi-Container Add & Oversized `Out` Guard):**
- **Adjust & Split:** Enabled `Adjust` and `Log Waste` on `LEVEL` containers and added a one-tap `Split` action (by `usualPackQty` pack size or equal parts `2..20`) via `ContainerSplitHelper` and `FirestoreInventoryRepository.splitBatch`, preserving zone, unit, expiry, unit cost, `purchaseId`, and photos with zero `firestore.rules` changes. Synced `stapleLevel` inside `adjustStock` when depleting the open container or adding back to `OUT`.
- **Multi-Container Add & Usual Pack:** Added container/batch `Count` (`1..20`) to `BatchEditorSheet` (`addBatches`) and `AddIngredientSheet` (`initialBatchCount`) for both `EXACT` and `LEVEL` modes, and exposed `usualPackQty`/`usualPackUnit` for `LEVEL` ingredients in `IngredientFormFields` and `EditIngredientDialog`.
- **Oversized `Out` Guard:** Added inline banner + **Split** shortcut on Ingredient Detail and confirmation dialogs when tapping `Out` on a single `LEVEL` container exceeding `usualPackQty * 1.05` across both Ingredient Detail and Fridge.

**Resolved in v1.8 (`SEMI-41` — Faster Stock Reduction: Bigger Steps, Presets, Custom Reduce & Clear All Stock):**
- **Pure Helpers (`:core:model`):** Added `StockReductionHelper` (`quickReductionOptions` for `1 pack` + `250/500/1000` or `2/5/10` steps strictly below current stock, and `dialogPresetChips` for `1 pack`, steps, `Half`, and `All`).
- **Atomic Clear All (`:core:domain`, `:core:data-firebase`):** Added `clearAllStock` soft-deleting all active batches, deleting attached `photoBlobs`, appending a `-ADJUST` audit `stockEvents` doc, and resetting the ingredient (`cachedTotalQty = 0.0`, `activeBatchCount = 0`, deleting `nearestExpiry`, clearing `needsReconciliation`, setting `stapleLevel = OUT` for `LEVEL`) as the final op in `<= 450`-op chunks. Keeps the ingredient, recipes, and price history intact with zero `firestore.rules` changes.
- **Fridge & Detail UI (`:feature:inventory`):** Fridge `EXACT` cards are now reduction-only (no `+` button; additions belong in Log Purchase or Ingredient Detail) and show only when `cachedTotalQty > 1e-9`: base step + 1 promoted bigger step (`1 pack` when set, else largest step) plus a `MoreVert` overflow menu (remaining steps, **Custom reduce…** reusing `AdjustOrWasteDialog(allowIncrease = false)`, and **Clear all stock** / **Clear all containers (Out)**). Ingredient Detail's summary card adds quick-reduce buttons + **Adjust…** + **Clear All**, and `AdjustOrWasteDialog` includes one-tap preset chips with exact precision.

**Resolved in v1.9 (`SEMI-44` — Tester Bug Report & Feedback Flows with GitHub-to-Jira Sync):**
- **Zero Firestore Pollution:** Feedback is never stored in Cloud Firestore (no new collections or `firestore.rules` changes).
- **Shared Models & Platform Bridge (`:core:model`, `:core:ui`, `androidApp`):** Added `FeedbackCategory`, `FeedbackArea`, non-PII `FeedbackDiagnostics` (app version, build number, platform, coarse OS, active screen, theme mode), `FeedbackDraft`, and `FeedbackLinkBuilder` (UTF-8 validation, CR/LF subject sanitization, `mailto:`, pre-filled GitHub Issue URLs, copyable Markdown). Added `rememberFeedbackActions` (`FileProvider` `feedback_attachments` on Android; `mailto:` / `UIActivityViewController` on iOS via `connectedScenes`).
- **In-App `FeedbackSheet` (`:feature:household`):** Material 3 `ModalBottomSheet` accessible from **Manage Home** and **Sign In** (`AuthScreen`), reusing `rememberPhotoPickerLauncher` for optional `<= 150 KB` compressed JPEG screenshots, logging zero-PII `feedback_submitted` telemetry.
- **Web, GitHub Templates & Jira Sync:** Added CSP-compliant `hosting/public/feedback.html` (`semi.aktiadi.id/feedback`, linked from all hosting pages), structured `.github/ISSUE_TEMPLATE/{bug-report,suggest-idea,feedback,config}.yml`, and `.github/workflows/sync-feedback-to-jira.yml` (creates linked Jira `Bug`/`Task` via repository secrets `JIRA_BASE_URL`, `JIRA_EMAIL`, `JIRA_API_TOKEN`, `JIRA_PROJECT_KEY` without ever printing private URLs).

**Remaining Next Steps:**
1. **Phase 1 Dogfooding & App Links:** Run real household loops on the latest Firebase App Distribution release APK and host `/.well-known/assetlinks.json` (with release signing SHA-256) on `semi.aktiadi.id` / `aktiadi.id` for direct Android App Link handling.
2. **Phase 2 Planning:** Scope and `/plan` on-device barcode scanning + Open Food Facts auto-fill, on-device receipt/expiry OCR, offline TKPI/USDA nutrition search, local expiry/leftover reminders, store coordinates (*Nearest* vs. *Cheapest*), and custom unit density overrides.
3. **Phase 4 Auto-Posting Decision:** Decide whether a grocery trip auto-posts a summary `EXPENSE` into `households/{id}/financeTransactions` by default or uses an opt-in toggle.
