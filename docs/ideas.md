# SEMI — Shared Idea Board & Wishlist

Welcome! This page is our plain-language space to shape **SEMI** together as we build and refine it. No technical jargon—just what would actually help in our kitchen and grocery runs every day.

---

## How to Add an Idea (30 Seconds)

Pick whichever way is easiest for you:

1. **Using the GitHub Form (easiest on your phone):** Go to the **Issues** tab → tap **New Issue** → choose **💡 Suggest an Idea** and fill in the boxes.
2. **Editing this page directly:** Tap the pencil icon (Edit) on this file and add a row to the **New Ideas Inbox** table at the bottom, or copy this mini-template:

```text
- Idea:
- Problem it solves:
- Area: (Fridge / Recipes / Shopping / Budget / Sharing / Other)
- Priority: (Must-Have / Nice-to-Have / Dream)
- Notes:
```

---

## What We're Thinking So Far

### Phase 1 — Everyday Essentials (First Version)

| Feature | What It Does in Plain English | Status / Your Thoughts? |
| :--- | :--- | :--- |
| **Shared Home** | Both of our phones stay in sync—when one person buys milk or finishes eggs, the other sees it right away. | Shipped (Phase 1) |
| **Fridge, Freezer & Pantry** | See what we have, where it's stored, and which items are expiring soon so food doesn't go to waste. | Shipped (Phase 1) |
| **Simple Pantry Staples** | Everyday basics (salt, oil, soy sauce, spices) just use **Full / Low / Out** instead of weighing grams. | Shipped (Phase 1) |
| **Quick Grocery Logging** | Log what we bought and where; it automatically refills the fridge and remembers the price for next time. | Shipped (Phase 1) |
| **What Can We Cook?** | Shows recipes we can make **right now** (prioritizing expiring food) and **almost ready** meals missing 1–2 items. | Shipped (Phase 1) |
| **Smart Shopping List** | Missing recipe items and low-stock items go straight to the list with estimated cost and which store is best. | Shipped (Phase 1) |
| **Trip Budget Meter** | Set how much money you want to spend on a grocery run and mark items **Must-Have** vs. **Nice-to-Have** to stay on budget. | Shipped (Phase 1) |
| **Leftovers & Next-Day Menu Ideas** | After cooking, save any unfinished food to the fridge or freezer—the next day it pops up at the top of **Home** & **Recipes** with safe fridge storage guidelines (seafood 1–2 days, rice/egg/santan 2–3 days, meat/general dishes 3–4 days, freezer 2–3 months) and quick **Mark Eaten / Discard** buttons. | Shipped (Phase 1) |
| **Nutrition & GGL Estimate (Simple)** | Optionally record calories, sugar, and salt/sodium per ingredient; SEMI estimates nutrition per serving with a simple **Green / Yellow / Red** badge based on Kemenkes GGL & WHO daily limits. | Shipped (Phase 1) |
| **Ingredient Categories & Unified Form** | Categorize ingredients across 12 types (Vegetables, Fruits, Meat, Seafood, etc.) with one-tap expiry suggestions and one shared New-Ingredient form across Fridge & Log Purchase. | Shipped (`#7`, `#8`) |
| **Global Canonical Ingredients** | Shared EN/ID/JP ingredient identity (`Garlic` = `Bawang putih` = `にんにく`) with 12-form distinction (`fresh` vs `powder` vs `fried`), offline starter catalog, and one-tap Auto-Link in Fridge. | Shipped (`SEMI-20`) |
| **Global Recipes & Dish Variants** | Share recipes globally across languages, group variants under one Dish card showing your best-matching version, plus an optional Private (Household only) toggle. | Shipped (`SEMI-21`) |
| **Quick-Subtract Home Screen Widgets** | One-tap `-` / `Full → Low → Out` Home Screen widget on Android (Jetpack Glance) and iOS App Intents / Shortcuts (free Apple ID compatible, pinned-first + Undo). | Shipped (`SEMI-22`) |
| **Theme Selector (Auto / Light / Dark)** | Switch the app appearance between **Auto (System)**, **Light**, and **Dark** themes from settings. | Shipped (`SEMI-23`) |
| **Purchase-Wide Tax on Log Purchase** | Enter pre-tax shelf prices per item, optionally mark tax-exempt/tax-included items, apply `%` (with quick `8%` / `10%` / `11%` presets) or fixed receipt tax across the whole trip, and recalculate exact per-item prices on save. | Shipped (`SEMI-37`) |
| **Staple Container Backups (`LEVEL` Mode)** | `Full / Low / Out` tracks your open bottle while extra packs show as **+N backups** with recorded quantities across Fridge, Detail, Widgets & Watch. Marking **Out** finishes the open bottle and auto-opens the next backup as **Full** (with Undo). Includes **Adjust**, **Split**, multi-container **Count**, and an oversized **Out** warning. | Shipped (`SEMI-38`, `SEMI-40`) |
| **Merge Duplicate Ingredients** | Merge two same-unit-family ingredients from Ingredient Detail (or a dismissible Fridge **Possible duplicates** hint) with live preview, `Swap` keep/remove picker, `EXACT ↔ LEVEL` support, and automatic re-parenting of batches, recipes, price history, purchases, shopping items & widget pins. | Shipped (`SEMI-39`) |
| **Faster Stock Reduction** | Deplete stock quickly without `+` additions on Fridge cards (additions go via Log Purchase or Ingredient Detail): base step + promoted bigger step (`1 pack` or largest step), overflow menu (**Custom reduce…**, more steps, **Clear all stock**), and one-tap preset chips (`1 pack`, steps, `Half`, `All`). | Shipped (`SEMI-41`) |
| **Invite Landing Page & App Links** | Static Firebase Hosting page at `semi.aktiadi.id/join/{code}` with verified Android App Links (`assetlinks.json`), Copy Code, and Firebase App Distribution beta download fallback. | Shipped (`SEMI-24`) |
| **Tester Bug Report & Feedback** | Submit bug reports, ideas, or feedback from **Manage Home**, **Sign In**, or `semi.aktiadi.id/feedback` with optional `<= 150 KB` screenshots, non-PII diagnostics, Email (`support@aktiadi.id`), and pre-filled GitHub Issues that auto-sync to Jira (zero Firestore pollution). | Shipped (`SEMI-44`) |

### Later Ideas (Phases 2–4)

| Feature | What It Does in Plain English | Status / Your Thoughts? |
| :--- | :--- | :--- |
| **Store Map & Best Price** | See saved stores on a map and sort your shopping list by **Nearest** or **Cheapest** store. | Later |
| **Barcode, Receipt & Nutrition Lookup** | Snap a photo of a receipt or scan a barcode instead of typing items one by one, plus automatic **TKPI / USDA / Open Food Facts** nutrition lookup. | Later |
| **AI Meal Ideas** | Ask AI to invent a meal using whatever is currently left in the fridge. | Later |
| **Weekly Meal Planner** | Plan meals for the week and generate one combined grocery list. | Later |
| **Full Budget & Forecasting** | Track income, bills, and remaining *"Safe-to-Spend"* money so you know what's available before shopping. | Later |
| **Rescue Alerts** | Get gentle reminders before ingredients or leftovers reach their safe window. | Later |

---

## Kitchen Reality Check (Questions for You!)

Feel free to jot answers right below any question:

1. **Where do we usually buy ingredients?** *(Supermarkets, wet markets, online delivery, specialty shops?)*
   - *Notes:*
2. **What's the most frustrating part of deciding what to cook on a busy day?**
   - *Notes:*
3. **Which pantry staples should definitely be simple `Full / Low / Out` instead of exact amounts?**
   - *Notes:*
4. **What annoys you most about keeping track of what's in the fridge or on a grocery list?**
   - *Notes:*
5. **When you're at the store with a set budget, what helps most?** *(Seeing total cost live, marking must-haves first, or comparing store prices?)*
   - *Notes:*
6. **Is there any must-have feature or daily habit we completely missed?**
   - *Notes:*

---

## New Ideas Inbox

Add your ideas below—big or small!

| Idea | Problem It Solves | Area | Priority | Notes / Suggested By |
| :--- | :--- | :--- | :--- | :--- |
| *(Example)* Quick "Out of Stock" button on fridge card | Saves tapping through menus when I finish the last egg | Fridge & Pantry | Must-Have | — |
