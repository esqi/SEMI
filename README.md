# SEMI — Our Home Kitchen, Recipe & Budget App

[![CI](https://github.com/esqi/SEMI/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/esqi/SEMI/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
![Coverage](https://img.shields.io/badge/coverage-87.3%25%20line%20%28gate%2086%25%29-brightgreen)

**SEMI** (*Stock, Expenses, Menu & Inventory*) is a shared Android, Wear OS, iOS, and watchOS app built with **Kotlin Multiplatform**, **Compose Multiplatform**, **SwiftUI** (watchOS), and **Firebase (Spark Free Plan)** to make everyday kitchen management effortless:

### Phase 1 Features
- **Household & Auth:** Firebase Auth (email/password with password reset + Google Sign-In on Android), biometric app lock, theme selector (`Auto` / `Light` / `Dark`), multi-household switcher, role boundaries (`OWNER`/`MEMBER`/`VIEWER`), 6-char invites & deep links (`semi.aktiadi.id`), and in-app Delete Account.
- **Fridge, Pantry & Global Catalog:** Ingredient catalog overlaid on a bundled offline EN/ID/JP `CanonicalIngredientCatalog`, storage zones (`FRIDGE`/`FREEZER`/`PANTRY`), `StockBatch` expiry tracking, quick `+/-`, waste logging, reconciliation, and EXIF-rotated compressed `<= 150 KB` batch photos.
- **Purchase Logger & Price Book:** Fast receipt logging, inline store/ingredient creation, combined or split packs, up to 5 zoomable receipt photos, self-learning Price Book, and live Home cycle spend.
- **Recipes, Leftovers & Nutrition:** Household-private and global variant-grouped recipes, live Ready/Almost-Ready expiring-first matcher, *Cook This* FEFO deduction, *PreparedMeal* leftovers with food safety guidelines, and optional Kemenkes RI G4-G1-L5 (sugar, sodium, fat) / WHO GGL nutrition badges (per-1-piece for `PIECE` items).
- **Rolling Shopping List & Budgets:** Auto-sync low stock & recipe deficits, smart pack-size round-up, `Lowest Price`/`Most Recent` estimates, `By Store`/`By Category` grouping, Home monthly budget progress bar, Trip Budget Cap + *Fit to Budget* deferral preview, and *Complete Shopping Trip*.
- **Widgets & Companion Watches:** Android Jetpack Glance quick-subtract widget (`QuickSubtractWidget`), iOS `AppIntents` shortcuts, Wear OS Compose M3 companion (`:wearApp`), and watchOS SwiftUI companion (`SEMIWatch`) via Spark-free phone-relayed JSON sync.

---

## Documentation & Idea Sharing

- **[System Design & Architecture (`docs/design-doc.md`)](docs/design-doc.md)** — Technical architecture, Firebase Spark data model, MVP specs, and phased roadmap.
- **[Engineering Knowledge Base & Runbook (`docs/knowledge-base.md`)](docs/knowledge-base.md)** — Verified Dec 2026 toolchain, AGP 9/KMP/GitLive `3.0.0` gotchas, Firebase Spark patterns, hygiene checklist, and commands.
- **Machine / AI-Readable Knowledge Base:** [`llms.txt`](llms.txt) · [`docs/kb/manifest.json`](docs/kb/manifest.json) · [`docs/kb/module-map.md`](docs/kb/module-map.md) · [`docs/kb/gotchas.md`](docs/kb/gotchas.md) — Compact, structured index for coding agents and automation.
- **[Shared Idea Board & Wishlist (`docs/ideas.md`)](docs/ideas.md)** — Plain-language feature overview, kitchen questions, and an inbox for new ideas.
- **Suggest an Idea (GitHub Form):** Open **Issues → New Issue → 💡 Suggest an Idea** ([`.github/ISSUE_TEMPLATE/suggest-idea.yml`](.github/ISSUE_TEMPLATE/suggest-idea.yml)) to submit an idea in 30 seconds from your phone or browser.

---

## Project Structure (11-Module KMP Graph)

```text
SEMI/
├── androidApp/              # Thin Android app shell + Glance widget (versionCode = base × 10)
├── wearApp/                 # Wear OS Compose M3 companion app (versionCode = base × 10 + 1)
├── composeApp/              # Shared Compose Multiplatform root, navigation & Koin wiring
├── iosApp/                  # Xcode project: iosApp (SwiftPM Firebase) + SEMIWatch (watchOS)
├── hosting/                 # Static Firebase Hosting pages (invite links, privacy, delete-account)
├── rules-tests/             # Firestore Emulator @firebase/rules-unit-testing suite
├── build-logic/             # Gradle convention plugins (semi.kmp.library / compose / feature)
├── core/
│   ├── model/               # Pure Kotlin domain models, Money, Quantity, Watch/Widget DTOs
│   ├── domain/              # Use cases, AppResult/AppError, SessionManager, PhotoStorage, runners
│   ├── data-firebase/       # GitLive Firebase 3.0.0 impls, NativePhotoBlobStore, Emulator setup
│   └── ui/                  # Fresh Kitchen Material 3 theme, MviViewModel, shared UI & bridges
└── feature/
    ├── household/           # Auth, onboarding, Home tab, household switching, invites & settings
    ├── inventory/           # Ingredients, storage zones, expiry batches & waste/reconciliation
    ├── recipes/             # Recipes, Ready/Almost-Ready matching, Cook This & leftovers
    └── shopping/            # Rolling shopping list, purchase logging, pack rounding & trip budgets
```

---

## Quick Start (Local Development)

1. **Install JDK 25** (ARM64 on Apple Silicon) and Android SDK (`compileSdk 37.2`):
   ```bash
   export JAVA_HOME="/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home"
   export PATH="$JAVA_HOME/bin:$PATH"
   ```
2. **Configure local Firebase files (git-ignored — never commit secrets):**
   - Copy `.firebaserc.example` to `.firebaserc` and fill in your Firebase project ID.
   - Place your downloaded `google-services.json` in `androidApp/google-services.json`.
   - Place your downloaded `GoogleService-Info.plist` in `iosApp/iosApp/GoogleService-Info.plist`.
3. **Start local Firebase Emulators** (debug builds auto-connect to Auth `9099` and Firestore `8080`):
   ```bash
   npx -y firebase-tools@latest emulators:start --only auth,firestore
   ```
4. **Run static checks, tests, coverage gate & verify builds:**
   ```bash
   ./gradlew detekt testAndroidHostTest koverXmlReport koverHtmlReport koverVerify :androidApp:assembleDebug :wearApp:assembleDebug :wearApp:testDebugUnitTest :composeApp:compileKotlinIosSimulatorArm64
   ```
   Coverage HTML report: `build/reports/kover/html/index.html` (enforced baseline: **`86%`** line coverage across non-UI business logic & ViewModels; currently **`87.3%`**).
5. **Validate Firestore rules & run emulator tests:**
   ```bash
   npx -y firebase-tools@latest deploy --only firestore:rules --dry-run --non-interactive
   npx -y firebase-tools@latest emulators:exec --project demo-semi-rules-test --only firestore "npm --prefix rules-tests test"
   ```
6. **Deploy Firestore rules/indexes or Hosting:**
   ```bash
   npx -y firebase-tools@latest deploy --only firestore --non-interactive
   npx -y firebase-tools@latest deploy --only hosting --non-interactive
   ```

See [`docs/knowledge-base.md`](docs/knowledge-base.md) for AGP 9.x, GitLive `3.0.0` native `Blob`, Xcode SPM, Wear OS/watchOS `versionCode`, and public repository hygiene details.
