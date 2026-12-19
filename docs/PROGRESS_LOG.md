# Progress Log

## 2026-12-19
- Added `CLAUDE.md` (module map, Windows build/test commands, rules, status table).
- Started this `PROGRESS_LOG.md`.
- Wired real engine to investigation UI: ViewModel calls `investigate()` off main thread,
  `withBillCheck()` enriches result with tariff verification, error states with EN/HI messages.
- Added 5 integration tests feeding M2 bill from `tgspdcl_ground_truth.json` through engine.
- Tests: 111 backend + 98 UI (93 existing + 5 new integration). assembleDebug: SUCCESS.
- Open: TGSPDCL tariff, sample demo, device testing, release APK.