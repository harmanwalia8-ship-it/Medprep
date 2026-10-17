# Phase 6 — Medprep premium UI / UX

Status: Source implemented on the development branch; Android CI and device QA required before production. **No change to the original PDF extraction, OCR limitations, progress merge algorithm, Google OAuth or grading semantics.**

## Visual direction

A focused medical study workspace rather than a generic dashboard or a promotional website.

- Type: keep locally bundled Archivo for compact headlines, Atkinson Hyperlegible for questions and explanations, IBM Plex Mono for timings, question numbers and technical metadata. No remote fonts or trackers.
- Material: quiet off-white/sage surfaces and deep emerald navigation; subtle warm-metal accent reserved for secondary emphasis. Avoid gradients on clinical PDF images and screenshots.
- Accessibility: touch-sized option controls, high-contrast focus outlines, accessible progressbar metadata, screen reader labels, respected system reduced-motion setting.
- Dark mode: deep green/charcoal surfaces with softened dividers, never CSS-filter or recolor the PDF itself.
- Interaction: optional Focus mode on QBank practice screens, session question progress, quick library search from keyboard. Focus mode affects presentation only; no timer, scoring or answer state changes.

## Screen layout

| Page | Phone (~360–430 CSS px) | Tablet (800–1300 CSS px) |
| --- | --- | --- |
| Dashboard | Single-column hero, compact stats, QBank selectors, study actions | Hero + stats, two-column workspace, persistent left navigation rail at >=1030px |
| Subject & lesson | One-column practice tools and clear lesson list | Two-column practice settings and lesson library |
| Question | Clean question card, large answer targets, sticky progress/navigation footer | Wider focused content; existing native original PDF crop layout preserved |
| Grand tests | Test provider picker, test list, attempts | Test list and attempt history alongside |
| Results | Score, accuracy, correct / incorrect / skipped, review panels | Comfortable wide reading layout and breakdowns |
| Bookmarks, notebook | Review action before list | Wider review lists |
| Settings | Single-column vault, cloud, appearance and preferences | Two-column cards with clear backup/cloud limitations |

## Risk controls

- Phase 6 CSS and JavaScript live in `app/src/main/assets/phase6.css` and `phase6.js`, after the prior presentation layer. This makes rollback straightforward and avoids changes to parser internals.
- The pre-existing JavaScript QBank engine, PDF.js, Marrow screenshot/GT import, IndexedDB, Android PDF/HTML vault, ZIP backup and optional Drive sync are deliberately unchanged.
- Source HTML gets new view-only heading and question focus/progress controls, no changed input, question, or test IDs.
- UI regression checks validate unique control IDs, styles for focus/reduced motion/tablet layouts, keyboard library search, true question-counter progress and focus-mode persistence.
- Phase 5 Robolectric vault backup/restore/corruption tests remain mandatory. The released Robolectric 4.13 dependency is used; 4.13.2 was invalid and is replaced.

## Headless visual QA (source preview, not physical-device QA)

Rendered the actual APK's embedded HTML/CSS in Chromium at 393×852 (phone), 800×1280 (portrait tablet) and 1280×800 (landscape tablet). Also exercised the quiz layout at phone and landscape-tablet widths with synthetic question content. **No horizontal overflow** was observed, and the question progress bar reflected “3 / 10” on both simulated viewports. The large-tablet navigation rail rendered as a column.

That inspection caught two issues that were corrected on the development branch: poor active-QBank-tab text contrast and duplicated statistics on the dashboard. The mobile layout now prioritizes the subject library above secondary practice tools. An empty study library no longer displays an irrelevant accuracy ring or disabled quick-practice control.

This is **simulated-browser layout testing**, not verification of actual Android font scaling, TalkBack behavior, input from a real PDF, or device rotation. Those device acceptance tests below still apply.

## Appearance compatibility

Phase 6 uses **Forest** as the new-install default but preserves all previous selectable palettes: Amber, Ocean, Teal, Indigo, Violet, Rose, Sepia and Graphite. The palette override stylesheet (`phase6-accent.css`) comes after the design system so it can change backgrounds, contrast, controls and the hero without touching question/PDF content. Auto-dark, forced dark and true-black modes remain supported. The theme regression gate (`tests/phase6-theme-smoke.js`) checks those rules and the settings selector. Existing explicit accent selections remain available.

## Manual device acceptance before merging

1. **Empty installation**: verify import screen, file picker, PDF scan results and first-run restore actions. There should be no misleading pre-populated metrics.
2. **Phone portrait 360/393/430px**: ensure no horizontal scroll, 44px minimum tap targets, legible options and functional bottom bar.
3. **Android tablet portrait + landscape**: test subject two-pane, QBank list, exams/attempts two-pane, sidebar at wide view, rotation while a quiz is in progress.
4. **Practice**: open a lesson, answer right/wrong questions, inspect explanation and PDF image, bookmark, note, Next/Back, turn Focus mode on/off, move to another screen and return without losing state.
5. **Timed exam**: open GT, change pace, answer/flag/skip, submit, review correct/incorrect/skipped counts and answer-key warning.
6. **Accessibility**: system large text, dark mode + auto, keyboard Tab and shortcut / or Ctrl+K, reduced-motion preference, TalkBack announcement of progress.
7. **Performance**: 100+ lessons, long explanations, 500+ questions and image-heavy Marrow PDF; scroll without jank, no memory leaks from observers.
8. **Sync**: manual ZIP to tablet plus original Drive prototype. **Do not label full Google Drive sync as validated** until real OAuth + two-device roundtrip tests pass.

## Current blockers for final release

The same app can be installed on both devices, but automatic Drive synchronization is still a beta needing production OAuth + signing SHA-1, physical device testing, encryption of cloud originals, retries and deletion tombstones. This UI phase does not solve those backend requirements.
