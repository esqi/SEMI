# SEMI — Our Home Kitchen, Recipe & Budget App

**SEMI** (*Stock, Expenses, Menu & Inventory*) is a shared Android & iOS app designed to make everyday kitchen management effortless:

- **Know what's in the fridge & pantry** (including expiry dates and low-stock alerts).
- **See what you can cook right now**—or what's just 1–2 ingredients away.
- **Shop smarter** with an automatic shopping list showing estimated prices, suggested stores, and a trip budget meter.
- **Keep everyone in sync** so both partners see the same fridge, recipes, and grocery list in real time.

---

## Documentation & Idea Sharing

- **[System Design & Architecture (`docs/design-doc.md`)](docs/design-doc.md)** — Technical architecture, Firebase data model, MVP specs, and phased roadmap.
- **[Shared Idea Board & Wishlist (`docs/ideas.md`)](docs/ideas.md)** — Plain-language feature overview, kitchen questions, and an inbox for new ideas.
- **Suggest an Idea (GitHub Form):** Open **Issues → New Issue → 💡 Suggest an Idea** ([`.github/ISSUE_TEMPLATE/suggest-idea.yml`](.github/ISSUE_TEMPLATE/suggest-idea.yml)) to submit an idea in 30 seconds from your phone or browser.

---

## Firebase Setup (Local)

1. Copy `.firebaserc.example` to `.firebaserc` and set your Firebase project ID.
2. Deploy Firestore rules and indexes:
   ```bash
   npx -y firebase-tools@latest deploy --only firestore
   ```
