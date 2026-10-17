# Medprep Phase 7 — Study intelligence and collections

Development branch: `phase-1-preserve-scanner` / draft PR #1. This is a **development beta**, not a signed production release. The legacy scanner and source vault were not replaced.

## Implemented

- **Study insights** from the existing per-question answer ledger: graded answers each day over the past seven days, seven-day accuracy, weakest lessons (at least three distinct graded questions and one mistake), and an upcoming revision calendar. Empty statistics are displayed as empty, not invented.
- **Due revision** reuses the original missed / guessed / uncertain / slow scheduling, and can launch a 20-question practice set from the insights screen; existing revision cards remain unchanged. The answer ledger includes actual graded grand-test submissions.
- **Named collections** from any practice question: create, rename, save/unsave, delete with tombstone, and practise available questions. Stable question IDs are stored, not device-specific `fp|lesson|question` pointers; files missing on one device remain referenced but unavailable until restored.
- **PYQ tags in custom test**: switch on PYQs only, then select all, Recent NEET, or AIIMS / INI-CET. Only questions explicitly tagged in scanned source are matched. Existing QBank cached lessons are reindexed locally where needed, without re-importing source files.
- **Sync/backup v3** extends the existing progress document (`col` field). Question membership additions/removals merge individually by modification timestamp, not by replacing the entire collection. Deleted collections keep a tombstone. Older v2 backups are still read, while v2 clients reject new v3 snapshots rather than silently losing collection information.
- Maintains Phase 6 accent palettes, focus mode, phone/tablet layout and original PDF/HTML/GT source handling.

## Implementation details

`phase7-core.js`: pure functions for tag index, calendar, seven-day trend, weak-topic ranking, and conflict-tolerant collection merge.

`phase7-ui.js` + `phase7.css`: view controller and accessible responsive presentation. The UI communicates only with `MedprepPhase7API`, which is provided by the original inline study engine in `index.html`.

`tests/phase7-smoke.js` runs in GitHub Actions before the Android debug build and covers question tag indexing, offline sync tombstones, real v3 merge, insights wiring and analytics; existing scanner and two-device offline merge gates remain active.

## Known limitations / release blockers

- Revision schedule is heuristic, not a validated learning prediction. Metrics include only *graded* answers recorded by the existing answer ledger; no data is fabricated for imported-but-not-attempted questions. The latest graded response for each question is used in weak-topic ranking.
- `Recent NEET` and `AIIMS` subsets depend entirely on the source QBank tagging these questions; no automatic year classification or inferred PYQ mapping is claimed.
- The app's existing Google Drive `appData` source files are **not end-to-end encrypted**. The manual progress sync can use an optional AES-GCM passphrase, but that is not automatic protection for PDFs/HTML and remote source files.
- Real Android OAuth, actual phone↔tablet sync, offline concurrent writes and data-loss recovery still require on-device testing. The cloud data path has not been certified transaction-safe.
- Production upgrade signing, signed APK installation and background cloud restore remain unverified. The independent debug APK package is `app.qbankpractice.dev`.
- Calendar bins are based on local device time; changing timezones or device clock may affect seven-day presentation and due ordering. Device timestamp precedence on concurrent edits is inherited from the existing sync model.
- This phase does not implement end-to-end encrypted source PDF syncing, permanent Delete Everywhere, or production distribution.

## Manual QA matrix

1. Import 1 Prepladder PDF, 1 Marrow screenshot PDF and 1 HTML QBank. Confirm original import results and test grading unchanged.
2. Complete seven graded questions across several lessons; check dates, answer counts, percentage and weakest topics. Submit a grand test; its graded answers must be included.
3. Miss/guess/answer slowly; revisit the revision calendar after due time. A due set must keep explanations, bookmark toggles, test navigation and correct source identifiers.
4. Tag selection: test Recent NEET, AIIMS/INI-CET and All PYQs against an HTML source containing matching and nonmatching items. Unsupported or untagged questions must not enter a tagged set.
5. Create and rename a collection, save and remove questions, practise them, exit and reopen; verify local persistence and item content.
6. On phone and tablet, sync concurrent collection additions/removals; verify tombstones, names and unavailable/missing PDF behavior, then reimport/restore source and retry.
7. Test 360px/393px phone, portrait tablet and wide tablet including dark/black and prior eight accent palettes, large text, focus mode, reduced-motion and TalkBack.
8. Test ZIP/manual encrypted-progress export and import, legacy v2 backup restore, failed Drive sync retry, full device storage and revoked OAuth.
9. Keep draft PR open until physical devices verify the above and Android APK runs successfully.
