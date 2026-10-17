# Medprep — Android source (Phase 5 development beta)

This is the beginning of the Android source project reconstructed from the user's Medprep **v1.8.1** APK. Only **`harmanwalia8-ship-it/Medprep`** is the target repository. `Medpreptests` is not part of this project.

## What is preserved

- The **original 7,463-line HTML/JavaScript** implementation is in `app/src/main/assets/index.html`. The same PDF.js 3.11.174 engine is downloaded and checksum-verified during builds, or can be extracted from the original APK. It retains the Prepladder, Marrow, HTML QBank and grand-test import/parsing paths and the current test/study/bookmark UI.
- Android WebView runs under the **same origin**, `https://appassets.androidplatform.net/index.html`, and app ID **`app.qbankpractice`** to preserve existing IndexedDB on eligible signed updates.
- Android file chooser supports multiple PDF/HTML imports; original progress/backups continue through the WebView bridge and Android Storage Access Framework (including a user-selected Google Drive document).
- The signed APK was not rebuilt or installation-tested locally in this environment. **Do not uninstall v1.8.1** until an upgrade path and backup are verified.

## Build

Open this directory in Android Studio with Android SDK 35 and JDK 17. Allow Gradle to sync, then build the Android app. Gradle wrapper is not bundled; Android Studio can generate it. AGP 8.7.3 and Kotlin 2.0.21 are configured. A GitHub Actions workflow builds a **separate** debug app (`app.qbankpractice.dev`) without touching your installed v1.8.1 data. For the original bundled fonts and exact PDF.js assets, run `python scripts/extract-original-assets.py /path/to/Medprep-1.8.1.apk`.

## Signing / data continuity

Release upgrades must use the **original signing keystore**, its alias and passwords, plus the original application ID. The key is intentionally excluded by `.gitignore`: keep it in a secure offline location and configure signing through local environment or `keystore.properties`. The keystore was provided separately, but its passwords/alias were not supplied and its certificate match has not been verified. Never commit secret passwords.

## Caveats

- Original PDF blobs remain in IndexedDB and are **mirrored** to native app-private storage. The new Settings → **Your PDF vault** card exports/imports PDFs as a SHA-256-verified ZIP through Android Storage Access Framework, including Google Drive if offered in the picker. Existing progress sync is separate. This initially uses approximately twice the PDF storage space. ZIP archives are **unencrypted**, so do not share them publicly.
- **Native PDF vault and manual PDF ZIP export/restore are now implemented on the development branch**, but require phone-side import and restore testing. They are not automatic Drive OAuth sync. Progress backups remain separate.
- Imported PDF analysis must be regression-tested across real Marrow, Prepladder, HTML QBank, answer-key and GT files, especially after any UI or parser refactor.
- GitHub Actions has successfully compiled the independent development APK. Download it from the latest successful run under **Actions → Android debug build → Artifacts**. It installs as `app.qbankpractice.dev`, alongside the original app, and will not see the original app data.

## Phase 5 source additions

- Local native HTML-source vault: when QBank HTML is imported, original HTML bytes are retained and SHA-256-verified in private app storage, then synced as a separate Google Drive appData object.
- Cross-device cloud library catalog: carries original subject assignments, including Marrow screenshot-PDF chapter grouping, so a tablet can re-import without reclassifying each chapter.
- First-run **Restore my library from Google Drive** entry from an empty installation.
- Optional stable debug/release signing via environmental credentials and GitHub Actions secrets; no keystore is committed.
- Scanner, synthetic PDF, HTML source bridge, and offline progress-merge CI checks. **Real phone/tablet cloud syncing has not been tested end-to-end.**

## Next phases

- Phase 2 follow-up: device testing, PDF storage consolidation, auto Drive sync, encryption, independent local/cloud deletion and error resilience.
- Phase 3: visually redesigned home, subject/library, exam and review screens; interactive empty states, accessible contrast and adaptive tablet layouts.
- Phase 4: parsing regression tests, analytics, search, filters, review/schedule features, QA, signed releases.
**Google Drive OAuth setup and signing are still required** before source-level cross-device synchronization can be verified on real phones or tablets. Drive appData originals are not end-to-end encrypted. See [`docs/GOOGLE_DRIVE_BETA.md`](docs/GOOGLE_DRIVE_BETA.md).

## Phase 7 — study intelligence (development beta)

A premium **Study insights** screen now reports seven-day graded answers, latest-answer weak lessons, spaced-repetition due dates and a revision launch button. Users can save questions by stable cross-device ID to named collections and practise those saved sets. The custom test builder supports **Recent NEET** and **AIIMS / INI-CET** question-tag filters when the original source provides those tags. The existing progress document moves to v3 with conflict-tolerant collection merging and deletion tombstones; older v2 backup imports are still recognized. All new analytics run locally and are only as complete as the recorded graded answers.

Read [`docs/PHASE7_STUDY_QA.md`](docs/PHASE7_STUDY_QA.md) for test coverage and caveats. Android device-level verification and live phone/tablet Google Drive OAuth remain release blockers. No production signed APK is claimed.

## Phase 8 — backup and recovery hardening (development beta)

Native PDF/HTML indexes use atomic persistence and fail visibly on corruption instead of interpreting a damaged catalog as empty. Manual ZIP backup refuses to omit missing/damaged PDF, HTML or answer-key sources. Device-only Drive removal choices are retained if a cloud restore is canceled or partially fails, and Settings now separates the **last confirmed cloud sync** from a live attempt. See [`docs/PHASE8_RECOVERY_QA.md`](docs/PHASE8_RECOVERY_QA.md) for the test and recovery checklist. A successful CI build does not constitute real Google OAuth or phone/tablet data-parity certification.

## Phase 9 — private signed candidate and APK update readiness

Development builds now use **1.9.0-rc1 (10900)** and display on-device package/version/certificate details behind a collapsed Settings panel. The debug build (`app.qbankpractice.dev`) is verified for package name, bundled assets and APK signature before upload. A separate, **manual** release-candidate workflow signs the production-package variant only when complete GitHub Actions keystore secrets and an approved signing SHA-256 are provided. An unsigned release APK is explicitly rejected, and `scripts/verify-apk-upgrade.sh` blocks mismatched certificates, package IDs and downgrades. All developer tests include `tests/phase9-release-smoke.js`.

See [`docs/PHASE9_RELEASE_QA.md`](docs/PHASE9_RELEASE_QA.md) for signing secrets, Google OAuth SHA-1, phone/tablet acceptance tests and upgrade precautions. This remains a **private development beta**: no live OAuth or hardware-device certification has been claimed.

## Medprep Next — independent signed preview

The `next` build variant (`app.qbankpractice.next`, launcher **Medprep Next**) is distinct from the older `app.qbankpractice` installation. It is **non-debuggable** and starts with independent app storage, leaving the older installed app untouched. CI validates and exports the unsigned Next APK. The owner signs it **offline** using their new, privately delivered personal JKS; no key, password, or key-derived signing secret is committed here. Read [`docs/MEDPREP_NEXT_SIGNING.md`](docs/MEDPREP_NEXT_SIGNING.md) for future build/update instructions. Actual on-phone install and live Drive OAuth still need owner-side validation.
