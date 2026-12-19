# KirayaBook

Rent and PG manager for small Indian landlords and PG owners. Native Android (Kotlin, Jetpack Compose, Room), fully offline, English and Hindi.

## What it does (MVP)

- Properties of two kinds: rooms/flats (one tenant per room) and PG/hostel (beds in shared rooms).
- Tenants with move-in date, rent, deposit, notice period, second number (parent), ID number stored encrypted.
- Rent cycles: same date for everyone, or from each tenant's joining date. First month pro-rata or full.
- Payments in UPI, cash, bank or cheque. Part payments, advance, deposit. Receipt numbers per financial year (KB-2026-27-0001).
- PDF rent receipts (with owner PAN when given) shared on WhatsApp.
- One-tap WhatsApp reminders with a UPI pay link and QR. SMS when WhatsApp is not installed.
- Late fee (flat or per day with a cap), monthly extras (food, maintenance, water), one-off charges, waive.
- Electricity by meter: enter one reading per room, the bill is split among occupants by days stayed or equally. Meter replacement handled.
- Notice, move to another room, move-out settlement with notice shortfall, deductions, deposit adjustment and a shareable statement.
- Home: month progress ring, who is overdue/due soon/paid, on-time streak, daily morning notification.
- Reports: month view, financial-year chart, year summary PDF for tax.
- Encrypted backup file (6-digit PIN, AES-GCM) and restore. App lock with fingerprint or phone lock.
- Undo after every save or delete.

## Backend

None needed for the MVP. All data stays on the phone. Payments go directly from tenant to owner by UPI, so the app never touches money. A backend only becomes useful later for multi-device sync, tenant self-service or online rent collection.

## Build

GitHub Actions (`.github/workflows/build-apk.yml`) runs the unit tests (`:rules:test`, `:app:testDebugUnitTest`) on every push to `main` and publishes a debug-signed APK as a GitHub release, for quick testing.

Release builds are signed on the developer's machine only; CI never holds the key. `D:\Android\build-app.ps1 kirayabook -Release` runs the tests and makes the signed APK and the Play AAB with the next versionCode. `app/build.gradle.kts` reads the key from `KB_KEYSTORE`, `KB_KEYSTORE_PASSWORD`, `KB_KEY_ALIAS` and `KB_KEY_PASSWORD`. Never commit a keystore or a password. A debug build cannot be updated by a release-signed one: uninstall once, after saving a backup file.

Play Store listing text and the App content answers: [play/README.md](play/README.md).

## Modules

- `rules/`: plain Kotlin, no Android. Money (paise as `Long`), rent periods, pro-rata, allocation of payments to oldest dues, late fee, electricity split, notice and settlement, receipt numbers, UPI links, message templates. Fully unit tested.
- `app/`: Room database, repository, Compose UI, PDF, sharing, notifications, backup.

## Decisions

- No login, no Firebase, no analytics, no ads, no paywall. Paid plans (spec S18) are out of the MVP.
- No Hilt and no navigation library: a small manual container and back stack keep the app small.
- How payments settle charges is computed (oldest first), not stored, so edits and deletes never leave stale links.
- Owner profile and settings live in DataStore. The backup file covers all records but not settings or photos.
- One electricity meter per room.
- The on-time streak counts months whose rent was fully paid by the 10th.

## Spec notes

Two acceptance examples in the spec disagree with its own rules. The code follows the rules:

- AC-14 prints ₹3,000 due; the rules as written give ₹6,000.
- AC-29 prints ₹3,600; its own formula gives ₹4,500.

## Privacy

See [PRIVACY.md](PRIVACY.md).
