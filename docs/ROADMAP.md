# Medprep product and Android migration roadmap

## Phase 1 — preserve scanner and introduce native project

- [x] Preserve the 7,463-line v1.8.1 source under app/src/main/assets/index.html.
- [x] Keep Android applicationId app.qbankpractice and same WebView HTTPS origin.
- [x] Kotlin native bridge for PDF/HTML document picking, existing progress sync, backup, clipboard and system bars.
- [x] Offline PDF.js is bundled in the Android build with checksums; original APK asset-extraction helper is available.
- [ ] Run Android device/emulator smoke tests; check signing-key certificate matches original before upgrade.

## Phase 2 — original-PDF backup and recovery

- [ ] Migrate original PDF blobs from IndexedDB into Android internal app files with SHA-256 verification; keep old copies until migration verified.
- [ ] Native library index: source, size, fingerprint, subjects/chapters, cached/offline state, last backup.
- [ ] Portable PDF archive saved using Android SAF (Drive can be chosen in file picker); retain original progress JSON sync separately.
- [ ] Restore archives and rebuild indexes/metadata on other devices.
- [ ] Delete-local-only vs remove-everywhere controls, with confirmation; recover missing source PDFs.
- [ ] Optional Drive API delta sync with OAuth, not required for offline use.

## Phase 3 — UI rebuild

- [ ] Unified premium minimalist design tokens across home, library, question, exam and results.
- [ ] Adaptive phone and tablet UI, rich dark mode, reduced motion and accessible touch targets.
- [ ] First-class PDF Library with storage / cloud state and backup indicators.
- [ ] Progress insights, review queue, smarter search and weak-topic overview.
- [ ] Preserve existing timers, marking, bookmark/mistake notebook, GT and PYQ behavior.

## Phase 4 — QA and release

- [ ] Fixture regression tests for Prepladder, Marrow screenshots, HTML QBank, GT PDFs and answer-key recognition.
- [ ] Test multi-file imports, duplicate detection and interrupted imports on actual devices.
- [ ] Confirm existing installed data survives upgrades signed with original key.
- [ ] Produce and verify signed APK and release notes.
