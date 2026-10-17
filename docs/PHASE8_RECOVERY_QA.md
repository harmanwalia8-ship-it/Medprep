# Phase 8 — backup integrity and recovery hardening

Status: development beta. The project remains on `phase-1-preserve-scanner` under draft PR #1, **not** a verified production build.

## What changed

1. **Crash-safe native source indexes.** Both PDF and HTML vaults use Android `AtomicFile`: a source catalog replacement is committed only after the new bytes are written. Interrupted writes can recover the last committed record. A damaged or unsupported index now triggers a visible failure rather than silently returning an empty collection. Saved PDF/HTML bytes are not automatically deleted if their index cannot be parsed.
2. **First import still works.** The first newly promoted PDF/HTML may initialize the initial manifest only if precisely one original source exists and no committed/unfinished index file exists. A populated vault missing its index is not reset.
3. **No misleading partial ZIP backups.** Portable ZIP export verifies the manifest and original source bytes; if any recorded PDF, HTML or separate grand-test answer key is missing or corrupt, export aborts rather than quietly excluding the file. The web UI also checks expected imported sources, source sizes and SHA-256 of native PDFs before presenting a destination picker.
4. **Cancel-safe Restore files removed from this device.** A restore now passes a temporary empty exclusion list for that request *without clearing the saved removals*. Only after Google authorization, source downloads, reimports, and progress merge succeed does it commit the cleared exclusion list. Canceled or failed attempts preserve the user's device-only removals so a normal auto sync does not unexpectedly redownload sources. Partial scans are not counted as successful restores.
5. **Accurate cloud-state communication.** Settings shows the date/time of the last confirmed Drive sync separately from a current attempt. Failed or partial syncs don't advance it. Errors don't falsely assert that the entire local library was unchanged after a partial download.
6. **CI regression gates.** Kotlin/Robolectric tests cover corrupted native manifest handling, interrupted writes, and strict ZIP backup verification. Node checks verify that the existing scanner, preservation of removal choices and the on-device update paths remain wired.

## Usage and recovery

- **Manual local backup:** Settings → Your document vault → Back up library + progress. If an original source is missing or damaged, the app shows an error instead of claiming that an incomplete ZIP was successful. Reimport the source, run Check vault, then back up again.
- **If vault index is reported damaged:** Don't clear app data. Existing source files are deliberately left in private storage. First recover from a known-good Medprep ZIP or reimport the original document. A damaged or missing index is not repaired automatically by trying to enumerate hashed filenames, because that would guess and potentially lose original file-to-subject identity.
- **Phone–tablet recovery:** Use the same Google account with a correctly configured OAuth client, test one device at a time, and verify the library after restore. If you previously removed a file on one device, choose Restore files removed from this device. If Google authorization fails, the original local removal choices remain.
- **Already connected users:** See **Last confirmed sync** in Settings. This records a successful run by this device; it is *not proof* that the other device has received the data yet. Sync on the second device to converge.
- **Privacy:** Local vaults are app-private. Google Drive source PDFs/HTML and portable ZIP originals are **not end-to-end encrypted**. Optional encryption applies to the progress envelope only. Don't upload confidential material.

## Still requiring on-device validation

- Emulator/physical phone and Samsung tablet: imports, first index creation, oversized Marrow chapters, source ZIP export, crash/relaunch during index write, corrupted archive error UX and reimport.
- Two-device Drive OAuth and restoration with concurrent offline answers, interrupted download, revoked OAuth, incorrect passphrase and lost network.
- Release signing certificate continuity, app update/restore data policy, Android background behavior and real device performance.
- A complete encrypted Drive source library, secure key recovery, and server-side permanent deletion with explicit tombstones are *not implemented*.

**This phase hardens the existing functionality; it does not implement an encrypted cloud service or prove complete phone–tablet parity without device tests.**
