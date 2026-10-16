# Medprep — Android source (phase 1)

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

- The current app retains original PDFs in IndexedDB on this device. Its existing sync file covers **progress only**, not PDFs.
- **Drive PDF-backup, restore and native PDF vault are next-phase work**, not implemented by this migration shell.
- Imported PDF analysis must be regression-tested across real Marrow, Prepladder, HTML QBank, answer-key and GT files, especially after any UI or parser refactor.
- No APK has been produced here because Android SDK/Gradle toolchain is not installed in the execution environment.

## Next phases

- Phase 2: native PDF vault, migration with checksums, archive-based Google Drive backup and verified restore, with separate delete-local versus delete-everywhere options.
- Phase 3: visually redesigned home, subject/library, exam and review screens; interactive empty states, accessible contrast and adaptive tablet layouts.
- Phase 4: parsing regression tests, analytics, search, filters, review/schedule features, QA, signed releases.