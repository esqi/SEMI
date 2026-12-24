---
description: Core architectural guardrails, Firebase Spark constraints, and public-repo hygiene for SEMI.
---

# SEMI Project Rules

## 1. Firebase Spark Plan Constraints
- Target the **free Firebase Spark plan** (Auth + Cloud Firestore only). Do **not** introduce Blaze-only services (Firebase Storage, Cloud Functions, App Hosting) unless explicitly approved.
- Store Phase 1 photos (receipts, barcodes, expiry labels) as compressed `<= 150 KB` JPEG/WebP blobs in `households/{householdId}/photoBlobs/{photoId}` behind a `:core:domain` `PhotoStorage` interface, fetched lazily on tap.

## 2. Public Repository Hygiene
- **Never commit** `.firebaserc`, `google-services.json`, `GoogleService-Info.plist`, `.env*`, `local.properties`, personal Firebase project IDs, or private Atlassian (`*.atlassian.net`) URLs.
- Keep `.firebaserc.example` as the committed template.

## 3. Security Rules & Architecture Boundaries
- Always delegate `firestore.rules` edits to `firestore-rules-author` and validate with `npx -y firebase-tools@latest deploy --only firestore:rules --dry-run --non-interactive`.
- Follow the phased MVP scope in `docs/design-doc.md` (`:core:model`, `:core:domain`, `:core:data-firebase`, `:feature:*`) and keep `:feature:finance` decoupled from `:feature:inventory`.

## 4. Machine-Readable Knowledge Base
- Start from `llms.txt` and `docs/kb/manifest.json` (`docs/kb/module-map.md`, `docs/kb/gotchas.md`) before modifying Gradle config, Firebase code, or module boundaries.

## 5. Git Workflow
- Maintain a linear git history: avoid merge commits whenever possible. Use **Rebase and merge** (or squash PR commits first, then rebase-and-merge) and pull with `--ff-only` or `--rebase`.
