# Google Drive sync: developer setup and test gates (Phase 4 beta)

This implements **Google Drive appDataFolder** synchronization, not the legacy Drive-document picker backup. The original QBank parser and IndexedDB remain offline-first. The current build is **beta** until Google OAuth setup and two-device import + convergence tests succeed.

## Account authorization setup

1. Create/select a Google Cloud project. Enable **Google Drive API**.
2. Set up the OAuth consent screen and test-user access when testing. Grant only the non-sensitive `https://www.googleapis.com/auth/drive.appdata` scope.
3. Under Google Cloud → OAuth clients, register an **Android** client for each package/signing-certificate pair:
   - Debug APK: `app.qbankpractice.dev` with the SHA-1 fingerprint of the actual debug APK signing certificate.
   - Release APK: `app.qbankpractice` with the SHA-1 fingerprint of the release signing certificate.
4. Both phone and tablet should install APKs using the same package ID and certificate, and select the **same Google account** in Medprep → Settings → Google Drive library sync.
5. Test using a stable signing key. **Ephemeral GitHub Actions debug keystores can change between builds**, breaking both APK updates and OAuth certificate registration. Do not confuse CI compilation with authorized Google Drive runtime success.
6. The Google sign-in grant is user initiated. Tokens are requested from Play services, kept only in memory for a single run, and not written to app storage/GitHub.

Android OAuth configuration is external to this source repository. There is deliberately **no API key, token, shared password or OAuth client secret** in the APK. The provided original .jks must not be published in Git history.

Google documentation:
- https://developers.google.com/workspace/drive/api/guides/appdata
- https://developer.android.com/identity/authorization
- https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationClient

### Stable development signing (Phase 5)

The Android project now accepts optional signing credentials from environment variables, so builds can reuse the same certificate across phones, tablets and updates. For the CI debug build, add the following GitHub Actions **repository secrets**, not Git-tracked files:

- `MEDPREP_DEBUG_KEYSTORE_BASE64`: base64-encoded dedicated development `.jks` certificate
- `MEDPREP_DEBUG_STORE_PASSWORD`
- `MEDPREP_DEBUG_KEY_ALIAS`
- `MEDPREP_DEBUG_KEY_PASSWORD`

With these configured, the workflow reconstructs the test keystore only inside the build runner, and Gradle signs `app.qbankpractice.dev` with it. Register that certificate's SHA-1 and debug package in Google's Android OAuth client configuration. When absent, Android's ephemeral default debug key is used, which may change across runners and break updates/OAuth registration. Do **not** use a production signing key for the debug application.

For local release builds, Gradle reads `MEDPREP_RELEASE_KEYSTORE`, `MEDPREP_RELEASE_STORE_PASSWORD`, `MEDPREP_RELEASE_KEY_ALIAS`, and `MEDPREP_RELEASE_KEY_PASSWORD` from environment variables. The provided original release signing key remains out of Git history.

## How this beta sync works

- Grand-test source PDFs are mirrored too. When an answer-key PDF is imported together with a test or added later, its original PDF is preserved and paired again during cloud/manual restoration. Existing keyed answers remain in the local parsed test record; physical-device verification remains necessary.
- Per-device library catalogs carry subject/bank mapping for ordinary PDFs and HTML, plus Marrow chapter groups and grand-test metadata.
- Imported PDFs and original HTML QBanks are mirrored in Android app-private storage, identified by SHA-256. Drive appData stores `mp_pdf_<sha256>.pdf` and `mp_html_<sha256>.html` objects per content hash, with original filename and parser fingerprint metadata.
- On sync, missing PDFs and HTML source files are downloaded and verified (type, size, SHA-256), then re-imported by the original QBank scanners.
- Each device writes `mp_progress_<device-id>.json` in Drive appData. Neither device overwrites the other device's file. Progress records and bookmarks merge using the existing `mergeDocs` machinery after downloads and re-imports.
- After merging, this device updates **its own** progress snapshot. Sync is manual unless the user enables automatic sync. Repeat on the other device to converge.
- The app may create extra data objects when the same PDF is imported twice under different names; future cleanup/dedup work remains.
- Existing manual JSON sync should be **disabled** while testing Drive automatic sync. Using two distinct sync mechanisms concurrently is not recommended.

## Known limitations

- **PDFs and HTML QBank sources are not end-to-end encrypted in this preview.** They are stored in a private Google Drive app-data area. Progress envelopes support optional user passphrase encryption, using existing Medprep settings. Keep this beta limited to non-confidential study documents.
- **HTML QBank source mirroring added in Phase 5.** Fresh HTML imports are preserved by the native HTML vault and uploaded to `mp_html_<sha256>.html` in Drive. Remote originals are hash-verified and parsed again by the original QImport parser. Old imports can be reselected to repair missing HTML source backups. This still needs real two-device QA.
- Automatic sync uses scheduled attempts while the app is active; Android may suspend the WebView when backgrounded. Robust WorkManager scheduling, network constraints, resumable recovery and retries remain follow-ups.
- A newly restored Marrow screenshot PDF may need manual chapter assignment and optical recognition verification. Screenshot-only PDFs must be tested on both devices before asserting parity.
- The backend uses resumable Drive uploads but currently retries failures by restarting a file; true chunk-resume and large-file recovery are not yet done.
- Cloud deletion is not implemented. Local removal must never silently delete remote PDFs. Remote duplicate metadata and permanent deletion will need tombstones.
- The provider can throttle or return errors; access-token refresh during an exceptionally large upload may require another sync.
- There is currently no end-to-end automated integration test using a real Google Drive account; Android compilation and synthetic scanner checks are necessary but insufficient.

## Portable ZIP fallback (Phase 5 reliability)

Medprep's **Back up PDFs** action now includes the original imported HTML QBanks too, as well as PDF subjects, Marrow screenshot PDFs, grand-test question papers, separate answer-key PDFs and the progress envelope. The archive contains a versioned HTML manifest and SHA-256-verified source files. Restoring the archive regenerates both PDF and HTML questions using the existing parsers. Old PDF-only backup ZIPs remain supported.

ZIP import validates source names, file sizes, SHA-256 digests, duplicate paths and maximum expanded sizes before publishing imported originals into the private app vault. The test runner checks parser and archive integration, but **must not be used as proof that the entire archive restore has been validated on two real devices**.

**Local removal behavior (Phase 5):** deleting a subject or grand test now records a device-only exclusion. Subsequent Google Drive syncs skip downloading that original back onto the same device, while leaving the Drive copy and the other device unchanged. In Settings, **Restore files removed from this device** clears those exclusions and downloads them again. A **Delete everywhere** operation and cloud deletion tombstones are **not yet implemented**—do not use local removal as a way to erase cloud data.

## Two-device acceptance test

1. On phone, import a Prepladder PDF containing multiple lessons; confirm exact option and answer counts.
2. Connect Google Drive; verify PDF and HTML sources appear once in the app-data folder without uploading personal files elsewhere. The app-data folder is hidden in the regular Drive UI.
3. On tablet, select the same Google account. Sync; verify original PDFs and HTML QBanks, question counts, subjects and lessons match the phone.
4. Bookmark, answer, and complete a test on phone; sync. Sync tablet; verify history and results.
5. Go offline on both devices, answer distinct questions, then reconnect. Sync phone/tablet/phone; verify both answer records survive and no bookmarks vanish.
6. Repeat with a real Marrow screenshot PDF, Prepladder PDF, GT + answer key; verify OCR/cropping behavior and metadata.
7. Test corrupted download, no permissions, expired token, Drive unavailable, storage full, and process death during transfer.
8. Verify on both a modern Android phone and Samsung tablet with larger display.
9. Verify remote deletions with explicit per-device retention policy **before** advertising complete cloud library management.

## Status

Source prototype committed to `phase-1-preserve-scanner` for development and review; not a production-ready release. Do not merge without a clean Android CI build and full phone/tablet QA.
