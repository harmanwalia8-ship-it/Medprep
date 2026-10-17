# Phone + tablet parity — required Medprep behavior

## Product requirement
A user can install Medprep on their Android phone and Android tablet and connect **the same Google account**. The QBank library, PDF originals, parsed subjects/lessons, tags, question metadata, bookmarks, mistakes, answers, sessions, grand-test attempts and settings must converge across both devices. Either device must remain useful offline.

**Do not claim that the present Google Drive progress JSON + manually exported PDF vault ZIP meets this requirement. It does not.**

## Incremental implementation / gates
1. Preserve the v1.8.1 Prepladder / Marrow / HTML / GT parser and existing offline experience. Add regression tests from representative PDFs, including screenshot-only PDFs (which need an explicit supported OCR route or clear unsupported warning rather than silent success).
2. Build Android Google Drive authentication and explicit user-granted app-scoped access; obtain the required Google Cloud OAuth configuration and Android app signing SHA registration. Don't bundle OAuth secrets or keystore passwords in source.
3. Stable document identity: SHA-256 of PDF bytes as a content hash, with logical library document ID that survives filename and device changes. Upload each new PDF once, encrypted as its own binary object; download missing PDFs and run the original parser locally, retaining valid QBank subject/test associations.
4. Sync a versioned encrypted manifest containing document IDs, fingerprints, import/parser version, subject mapping, revision IDs, deletion tombstones and remote blob references. Never delete remote items just because a device is missing its local file; support **Remove from device** separately from **Delete everywhere**. Verify downloaded bytes and reject invalid ZIP/PDF/imports.
5. Sync progress separately and frequently via the existing merge logic (not overwriting the other device's achievements). Ensure all import- or device-specific identifiers are stable across imports. Use single-writer optimistic concurrency with generation/ETag checks + retries; **never** blindly last-writer-wins an entire remote sync document. Store failed pending operations offline and retry on resume / network availability.
6. Provide explicit **Connected account**, **Last synced**, **Sync now**, queued uploads, offline state, conflicted item count, local/Drive storage and a restoration test. Sync tokens must use secure Android storage. Encryption passphrase must be recoverable only by the user; state clearly that loss means encrypted data cannot be recovered.
7. Test: import on phone => auto appears on tablet; progress edits both ways; concurrent offline answers; name collisions; deletes; corruption; restore after app clear/reinstall; Google Drive unavailable; storage full; Wi-Fi/mobile data; tablet responsive layout. APK must be compiled and smoke-tested before calling release-ready.

## Current implementation (as of Phase 2)
- Imported PDF survives app restarts in IndexedDB and an app-private native PDF vault.
- Manual ZIP backup/restore uses Android SAF: can save to Google Drive where available, but **does not automatically sync the PDF library**.
- Existing progress sync can link both devices to the **same manually selected Drive JSON file** and merge some progress. It is *not transaction-safe* during simultaneous device writes.
- Both phones and tablets can run the same debug APK build, but this alone does not mean their data will sync automatically.

## Migration
User explicitly permits **re-importing old PDFs into the replacement app**. No old app-data migration is required. Never commit the signing keystore to git; it is sensitive even for a personal app.