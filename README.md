# SEMI — Our Home Kitchen, Recipe & Budget App

**SEMI** (*Stock, Expenses, Menu & Inventory*) is a shared Android & iOS app built with **Kotlin Multiplatform**, **Compose Multiplatform**, and **Firebase (Spark Free Plan)** to make everyday kitchen management effortless:

- **Know what's in the fridge & pantry** (including expiry dates, batch tracking, and low-stock alerts).
- **See what you can cook right now**—or what's just 1–3 ingredients away, with leftover suggestions and safe storage guidance.
- **Shop smarter** with an automatic shopping list showing estimated prices, suggested stores, smart pack-size rounding, and a trip budget meter.
- **Keep everyone in sync** so both partners see the same fridge, recipes, and grocery list in real time.

---

## Documentation & Idea Sharing

- **[System Design & Architecture (`docs/design-doc.md`)](docs/design-doc.md)** — Technical architecture, Firebase Spark data model, MVP specs, and phased roadmap (Draft v0.5).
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

1. **Install JDK 21** (ARM64 on Apple Silicon) and Android SDK (`compileSdk 37.2`):
   ```bash
   export JAVA_HOME="/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
   ```
2. **Configure local Firebase files (git-ignored — never commit secrets):**
   - Copy `.firebaserc.example` to `.firebaserc` and fill in your Firebase project ID.
   - Place your downloaded `google-services.json` in `androidApp/google-services.json`.
   - Place your downloaded `GoogleService-Info.plist` in `iosApp/iosApp/GoogleService-Info.plist`.
3. **Start local Firebase Emulators** (debug builds auto-connect to Auth `9099` and Firestore `8080`):
   ```bash
   npx -y firebase-tools@latest emulators:start --only auth,firestore
   ```
4. **Run tests & verify builds:**
   ```bash
   ./gradlew testAndroidHostTest :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64
   ```
5. **Deploy Firestore rules and indexes:**
   ```bash
   npx -y firebase-tools@latest deploy --only firestore:rules --dry-run --non-interactive
   npx -y firebase-tools@latest deploy --only firestore --non-interactive
   ```

See [`docs/knowledge-base.md`](docs/knowledge-base.md) for AGP 9.x, GitLive `3.0.0` native `Blob`, Xcode SPM, and public repository hygiene details.
