# Security Policy

## Reporting a Vulnerability

If you discover a security or privacy vulnerability in **SEMI** (including Firestore Security Rules bypasses, cross-household data exposure, or accidental PII telemetry leaks), **please do not open a public GitHub issue.**

Instead, please report it privately using **GitHub Security Advisories**:
`https://github.com/esqi/SEMI/security/advisories/new`

Include:
1. A clear description of the issue and affected path/collection/module.
2. Steps or a minimal test case to reproduce (against the Firebase Emulator when possible).
3. Impact assessment and any suggested fix.

## Scope & Privacy Guardrails
- Never include real Firebase credentials (`google-services.json`, `GoogleService-Info.plist`, `.firebaserc`, service account keys) in issues, PRs, or reports.
- SEMI enforces zero-PII telemetry (no emails, passwords, display names, invite codes, or household names in Analytics/Crashlytics).
