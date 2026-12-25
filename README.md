# SEMI — Our Home Kitchen, Recipe & Budget App

[![CI](https://github.com/esqi/SEMI/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/esqi/SEMI/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
![Coverage](https://img.shields.io/badge/coverage-88.9%25%20line%20%28gate%2086%25%29-brightgreen)

**SEMI** (*Stock, Expenses, Menu & Inventory*) is a shared Android & iOS app built with **Kotlin Multiplatform**, **Compose Multiplatform**, and **Firebase (Spark Free Plan)** to make everyday kitchen management effortless:

### Phase 1 MVP (Complete)
- **Household & Auth:** Firebase Auth (email/password + Google Sign-In), multi-household switcher, role boundaries (`OWNER`/`MEMBER`/`VIEWER`), 6-char invites & deep links.
- **Fridge & Pantry Inventory:** Ingredient catalog, storage zones (`FRIDGE`/`FREEZER`/`PANTRY`), `StockBatch` expiry tracking, quick `+/-`, waste logging, reconciliation, and compressed `<= 150 KB` batch photos.
- **Purchase Logger & Price Book:** Fast receipt logging, inline store/ingredient creation, combined or split packs, up to 5 receipt photos, self-learning Price Book, and live Home cycle spend.
- **Recipes, Leftovers & Nutrition:** Recipe CRUD, live Ready/Almost-Ready expiring-first matcher, *Cook This* FEFO deduction, *PreparedMeal* leftovers with food safety guidelines, and optional Kemenkes RI G4-G1-L5 / WHO GGL nutrition badges.
- **Rolling Shopping List & Budgets:** Auto-sync low stock & recipe deficits, smart pack-size round-up, `Lowest Price`/`Most Recent` estimates, `By Store`/`By Category` grouping, Home monthly budget progress bar, Trip Budget Cap + *Fit to Budget* deferral preview, and *Complete Shopping Trip*.

---

## Documentation & Idea Sharing

- **[System Design & Architecture (`docs/design-doc.md`)](docs/design-doc.md)** — Technical architecture, Firebase Spark data model, MVP specs, and phased roadmap (v1.0 — Phase 1 MVP Complete).
- **[Engineering Knowledge Base & Runbook (`docs/knowledge-base.md`)](docs/knowledge-base.md)** — Verified Dec 2026 toolchain, AGP 9/KMP/GitLive `3.0.0` gotchas, Firebase Spark patterns, hygiene checklist, and commands.
- **Machine / AI-Readable Knowledge Base:** [`llms.txt`](llms.txt) · [`docs/kb/manifest.json`](docs/kb/manifest.json) · [`docs/kb/module-map.md`](docs/kb/module-map.md) · [`docs/kb/gotchas.md`](docs/kb/gotchas.md) — Compact, structured index for coding agents and automation.
- **[Shared Idea Board & Wishlist (`docs/ideas.md`)](docs/ideas.md)** — Plain-language feature overview, kitchen questions, and an inbox for new ideas.
- **Suggest an Idea (GitHub Form):** Open **Issues → New Issue → 💡 Suggest an Idea** ([`.github/ISSUE_TEMPLATE/suggest-idea.yml`](.github/ISSUE_TEMPLATE/suggest-idea.yml)) to submit an idea in 30 seconds from your phone or browser.

---

## Project Structure (10-Module KMP Graph)

```text
SEMI/
├── androidApp/              # Thin Android app shell (com.android.application)
├── composeApp/              # Shared Compose Multiplatform root, navigation & Koin wiring
├── iosApp/                  # Xcode SPM project (firebase-ios-sdk: Auth + Firestore)
├── build-logic/             # Gradle convention plugins (semi.kmp.library / compose / feature)
├── core/
│   ├── model/               # Pure Kotlin domain models, Money/CurrencySpec, Quantity, UnitType
│   ├── domain/              # Use cases, AppResult/AppError, SessionManager, PhotoStorage, interfaces
│   ├── data-firebase/       # GitLive Firebase 3.0.0 impls, NativePhotoBlobStore, Emulator setup
│   └── ui/                  # Fresh Kitchen Material 3 theme, MviViewModel, shared UI & bridges
└── feature/
    ├── household/           # Auth, onboarding, household switching & invites
    ├── inventory/           # Ingredients, storage zones, expiry batches & purchases
    ├── recipes/             # Recipes, Ready/Almost-Ready matching, Cook This & leftovers
    └── shopping/            # Rolling shopping list, pack-size rounding & trip budgets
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
4. **Run tests, coverage gate & verify builds:**
   ```bash
   ./gradlew testAndroidHostTest koverXmlReport koverHtmlReport koverVerify :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64
   ```
   Coverage HTML report: `build/reports/kover/html/index.html` (enforced baseline: **`86%`** line coverage across non-UI business logic & ViewModels; currently **`88.9%`**).
5. **Deploy Firestore rules and indexes:**
   ```bash
   npx -y firebase-tools@latest deploy --only firestore:rules --dry-run --non-interactive
   npx -y firebase-tools@latest deploy --only firestore --non-interactive
   ```

See [`docs/knowledge-base.md`](docs/knowledge-base.md) for AGP 9.x, GitLive `3.0.0` native `Blob`, Xcode SPM, and public repository hygiene details.
