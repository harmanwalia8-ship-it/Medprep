# Phase 9 — signed APK release candidate and phone/tablet verification

Status: **development / private release-candidate preparation**, not a certified production release. Phase 8's final Android CI build passed. Phase 9 code, build identity diagnostics, and release gate are committed in the existing development branch / draft PR #1. Real Google OAuth and two-device QA require actual Android devices.

## Artifacts and install behavior

| Artifact | Android package | Signing | Install / update |
| --- | --- | --- | --- |
| Debug APK from `Android debug build` | `app.qbankpractice.dev` | Test / debug certificate; optionally pinned by repo secrets | Installs alongside `app.qbankpractice`; will only update previous debug builds if their signing certificates match |
| Private candidate from `Signed Medprep release candidate` | `app.qbankpractice` | **Mandatory provided release keystore** + pinned SHA-256 validation | Can update `app.qbankpractice` only if its certificate matches the already-installed package and versionCode is higher |

Both are currently version **1.9.0-rc1**, **versionCode 10900** (debug adds `-debug` to the displayed versionName). The candidate is not generated without private signing secrets. If the certificate of an old APK doesn't match, Android prevents an in-place update; uninstalling the old app will erase its app-private QBank data. Export a complete backup first.

The APK provides **Settings → Sync and backup → App details and update identity** (collapsed by default). It shows the installed package, version, debug/release type, certificate **SHA-256** (upgrades) and **SHA-1** (Google OAuth), with a copy action. The fingerprint is public certificate data, not a signing secret.

## Owner setup: build the private signed candidate

Never commit the original JKS, signing passwords, tokens, or keystore base64 to the repository. In the `Medprep` GitHub repository, use **Settings → Secrets and variables → Actions → New repository secret**:

1. `MEDPREP_RELEASE_KEYSTORE_BASE64` — base64 of the intended production-package JKS, stored privately as a GitHub Actions secret.
2. `MEDPREP_RELEASE_STORE_PASSWORD` — JKS/store password.
3. `MEDPREP_RELEASE_KEY_ALIAS` — alias to sign with.
4. `MEDPREP_RELEASE_KEY_PASSWORD` — key password.
5. `MEDPREP_RELEASE_CERT_SHA256` — the *approved original install / intended release certificate's* SHA-256 fingerprint (hex; colons optional).

To obtain the certificate fingerprint locally: `keytool -list -v -keystore my-keystore.jks -alias MY_ALIAS` (reads certificate, no private key export). To confirm the old installed APK's certificate, use Android SDK `apksigner verify --print-certs my-original.apk`. **Compare the two first.** If they differ, the new APK cannot replace that original without an uninstall, and any existing app-private data must be backed up independently.

**Manual workflow:** `Actions → Signed Medprep release candidate → Run workflow`, explicitly select the branch and enable the private QA confirmation. GitHub manual workflow dispatch normally requires the workflow to exist on the repository's default branch; while Phase 9 is only in the development branch, the workflow may not yet appear in the Actions menu. Do not merge the draft PR just to obtain an APK without reviewing it.

The workflow runs QBank, UI, recovery, two-device merge, and native Android tests; assembles the release variant; then checks Android signing scheme, certificate SHA-256 against the protected value, exact package and version, bundled offline JS and APK SHA-256. **It will not upload a candidate if any check fails.** Artifacts are private QA outputs with a 14-day retention.

### Development APK certificate continuity

Current debug CI builds continue to work without secrets, but default GitHub Actions debug signing may change from run to run. For reproducible upgrades and Google OAuth on the debug package, configure separately:

- `MEDPREP_DEBUG_KEYSTORE_BASE64`
- `MEDPREP_DEBUG_STORE_PASSWORD`
- `MEDPREP_DEBUG_KEY_ALIAS`
- `MEDPREP_DEBUG_KEY_PASSWORD`

Use a **dedicated development keystore** instead of your personal release JKS. Different fingerprints for the debug and release package are normal. The development APK should *not* overwrite any existing production-package installation.

### APK upgrade comparison

With Android SDK build-tools available, run:

```bash
bash scripts/verify-apk-upgrade.sh previously-installed.apk new-candidate.apk
```

The script checks **same Android package**, **same APK signing-certificate SHA-256**, and **strictly increasing versionCode**, blocking risky or impossible updates. Mocked positive/negative cases for this script are tested in `tests/phase9-release-smoke.js`. Comparison of APK metadata is not a guarantee of app-data compatibility, so still make a source ZIP and test on device.

## Google Drive OAuth validation

1. Enable Google Drive API in an owned Google Cloud project and create OAuth Android clients with package and **SHA-1**:
   - Debug: `app.qbankpractice.dev` with this *installed debug APK's* signing SHA-1.
   - Release: `app.qbankpractice` with the intended *signed candidate APK's* SHA-1.
2. On the phone and tablet, install the **same package and certificate**. Google OAuth identity includes both package name and signing cert; matching user email alone is insufficient.
3. Choose the same Google account through each device's in-app Drive authorization. Do not assume CI or a Node progress merge proves live OAuth and cloud transfers.
4. Import real PDF, HTML QBank, Marrow screenshot, a grand test + separate answer key; check exact counts/options/answers/lesson grouping on both devices.
5. Go offline, answer *different* questions on both devices; re-enable data/Wi-Fi, sync **phone → tablet → phone** and inspect bookmarks, collections, notebook, attempts, mistakes and weak-topic analytics.
6. Simulate canceled authorization, wrong passphrase, airplane mode mid-sync and local-only file removal + restore; verify failed restores don't erase the removal choices. Reopen after process death.
7. Run source ZIP backup; restore to the other device; compare question and subject counts and confirm missing-source protection.

## Release blocking conditions

- Real Android phone and tablet imports, scan correctness, Drive OAuth, restoration, offline conflict convergence, airplane mode and crash/relaunch behaviors must pass.
- Verify release APK updates safely from any installed predecessor (same package and certificate, increasing versionCode), or explicitly perform a backup + clean install.
- Maintain an accessible recovery ZIP before uninstall, wiping, reinstall or moving devices. Original PDFs/HTML inside a ZIP and Google Drive appData **are not end-to-end encrypted**; do not use confidential documents.
- Verify Google consent and Drive scope availability on the actual release certificate. Signing secrets and Cloud OAuth configuration are external and **cannot be validated by CI without the owner's credentials / devices**.
- Test large Qbank PDFs, Marrow screenshot OCR, grand-test key matching, phone/tablet layout, dark/black mode, timers and text accessibility.
- Do not publish as production or merge the PR solely because Android CI is green.
