# Guided Investigation — UI Implementation Report

> Historical UI branch document. For the integrated build and verification status see the [final report](FINAL_INTEGRATION_REPORT.md).

**Branch:** `feature/guided-investigation`
**Date:** 19 December 2026

---

## Completed Features

### Six-step guided investigation workflow

1. **Current Bill** — Lists saved bills (newest first). User picks one. Shows bill summary with dates, units, amount and meter number. Graceful empty state when no bills are saved.

2. **Previous Bill** — Filters saved bills for same meter and utility, earlier end date. "No previous bill" option is prominent. Handles the case where no eligible prior bill exists.

3. **Meter Reading Evidence** — Shows saved readings for the same meter. User can select existing readings, photograph a new meter (reusing Viewfinder + meter OCR), or enter a reading manually with date. Manual entry validates kWh format.

4. **Household Changes** — Three simple Yes/No/Unsure toggles: more people, new appliance, more hours. "Nothing changed" and "Not sure" quick-select buttons. Text field for appliance name only when user says they added one. Clear-answers option.

5. **Diagnosis** — Shows billing period comparison, days breakdown, daily consumption rates, and findings from the investigation engine. Confidence indicator (high/moderate/low). All assumptions and limitations are shown alongside findings.

6. **Next Action** — One primary recommended action with explanation. Secondary findings listed below. "Start again" button returns to clean state.

### Navigation

- **CameraScreen.kt** — "Investigate" tab added to the mode tab bar alongside Meter Photo, Meter Test, Bill and Records
- **RecordsScreen.kt** — "Why is my bill high?" link added to the Records list, above Usage, Savings and Letter links
- Back navigation works through all six steps; BackHandler preserves linear back flow
- Starting a new investigation clears all previous state

### Integration

- Contract types (from `docs/INVESTIGATION_CONTRACT.md` v1) implemented in `InvestigationPreview.kt`
- Helper extensions `meterKey()`, `BillEntry.meterKey`, `SavedTest.belongsTo()` defined to match Codex specification
- Preview `investigate()` function returns deterministic results based on available inputs
- All investigation types in package `bijlicheck.vision.records`

### Localisation

- 67 new English strings covering all steps, causes, actions, confidence levels
- 67 matching Hindi translations following existing Hindi patterns
- No hardcoded user-facing strings in the investigation flow

---

## Files Changed

| File | Type | Lines Changed |
|---|---|---|
| `app/src/main/kotlin/InvestigationScreen.kt` | New | ~770 lines |
| `app/src/main/kotlin/InvestigationPreview.kt` | New | ~200 lines |
| `app/src/main/kotlin/CameraScreen.kt` | Modified | +4 lines |
| `app/src/main/kotlin/Capture.kt` | Modified | +2 lines |
| `app/src/main/kotlin/RecordsScreen.kt` | Modified | +5 lines |
| `app/src/main/res/values/strings.xml` | Modified | +67 entries |
| `app/src/main/res/values-hi/strings.xml` | Modified | +67 entries |
| `docs/INVESTIGATION_PLAN.md` | New | Implementation plan |

### Files NOT modified

All billing, meter, truth-test, letter and xray files remain unchanged. Existing features are preserved exactly.

---

## Existing Components Reused

| Component | Source | Usage |
|---|---|---|
| `Page()` | TruthScreen.kt | All step content containers |
| `Actions()` | ReviewScreen.kt | Bottom navigation bars |
| `Entry()` | ReviewScreen.kt | Text fields with validation |
| `Choice()` | BillScreen.kt | Radio-button toggles |
| `Heading()` | BillScreen.kt | Section headers |
| `Fact()` | ReviewScreen.kt | Label–value rows |
| `Hint()` | TruthScreen.kt | Explanatory notes |
| `Problem()` | TruthScreen.kt | Red warning text |
| `DayEntry()` | ReviewScreen.kt | Date input |
| `Rule()` | Look.kt | Dividers |
| `BlockButton`, `TextButton` | Look.kt | Primary and text buttons |
| `Tabs()` | RecordsScreen.kt | Tab container |
| `LinkRow()` | RecordsScreen.kt | Clickable links |
| `Viewfinder()` | CameraScreen.kt | Camera + gallery photo capture |
| `StepName()` | TruthScreen.kt | Step heading |
| `Look` palette | Look.kt | All colours and typography |
| `MeterCheck` pattern | ReviewScreen.kt | Photo review with OCR |
| `BillSummary` builder | BillScreen.kt | Bill detail display |
| `SavedRecords` | Capture.kt | Record store |
| `MeterLabel`, `MeterDetails` | MeterLabel.kt | Meter OCR results |
| `recogniseMeter` | MeterReader.kt | Meter OCR engine |
| `meterRecord` | MeterLabel.kt | Meter property record |

---

## Design Decisions

- **No Material 3** — Stayed with the existing meter-inspired design system (Look.kt: pale casing, dark ink, LCD green, red lamp)
- **No new dependencies** — Zero additions to build.gradle.kts
- **No new permissions** — Camera, gallery and location permissions already exist
- **No network code** — All offline; investigation engine is deterministic and local
- **Preview adapter pattern** — InvestigationPreview.kt provides the contract types and a stub engine; will be replaced by Codex's BillInvestigation.kt during controlled merge
- **Linear back navigation** — Each step has BackHandler going to the previous step; deep back preserves state via `rememberSaveable`

---

## Build and Test Results

```
Task           Result
─────────────────────────────────────
compileDebugKotlin   PASSED
testDebugUnitTest    93 passed, 0 failed
billing:test         5 passed, 0 failed
lintDebug            0 errors, existing warnings only
assembleDebug        APK produced
```

**APK:** `app/build/outputs/apk/debug/app-debug.apk` (52 MB, debug, unsigned)

---

## Integration Status

| Component | Status |
|---|---|
| Contract types (UsageChange, InvestigationInput, etc.) | Implemented in InvestigationPreview.kt |
| investigate() function | Preview stub provided; returns deterministic results |
| meterKey() extension | Implemented matching contract |
| BillEntry.meterKey property | Implemented matching contract |
| SavedTest.belongsTo() | Implemented matching contract |
| Codex BillInvestigation.kt | Pending merge from Codex workspace |
| Real diagnosis engine | Pending |
| SavedRecords.kt Codex changes | Pending merge (Timing-aware test loading) |

### Integration steps remaining

1. Merge Codex's `BillInvestigation.kt` → `app/src/main/kotlin/BillInvestigation.kt`
2. Delete `InvestigationPreview.kt` (or remove its duplicate type definitions and stub function)
3. Merge Codex's `SavedRecords.kt` changes (Timing filter in tests(), meterKey helpers)
4. Merge Codex's `HomeUsage.kt`, `Letter.kt`, `BillCheck.kt` changes
5. Rebuild and verify the real engine produces correct results
6. Physical device verification of complete flow

---

## Known Limitations

1. **Preview engine** — Current `investigate()` returns simplified results. Real engine will provide richer findings with proper source IDs, BillCheck integration, and meter-screening analysis.

2. **Manual reading entry** — Generates synthetic IDs (`manual-{timestamp}`) that won't survive app restart. Real persistence needs to save a proper meter record through CaptureStore.

3. **Quick meter photo save** — The `QuickMeterSave` composable duplicates some logic from `MeterCheck`. Refactored to a shared component after merge.

4. **No investigation result persistence** — Investigation results are session-only. Users must re-run the investigation after app restart.

5. **No sample/demo data** — The investigation works with real saved records only. A demo mode with synthetic data would require additional infrastructure.

6. **Physical device testing** — Not yet performed. See checklist below.

---

## Physical Device Testing Checklist

- [ ] Fresh install and first launch
- [ ] "Investigate" tab visible and navigable
- [ ] Complete flow with saved bills: current bill → prior bill → readings → changes → diagnosis → action
- [ ] Complete flow without prior bill
- [ ] Flow with manual meter reading entry
- [ ] Flow with new meter photo capture during investigation
- [ ] Camera permission denied → gallery route works
- [ ] Back navigation at every step
- [ ] App restart mid-investigation (state loss expected — acceptable for v1)
- [ ] Hindi language: all labels correct and readable
- [ ] Small screen (portrait mode, ≤5 inch display)
- [ ] TalkBack: step navigation, bill selection, checkbox toggles
- [ ] Airplane mode: all functionality available
- [ ] Existing features (Meter Photo, Meter Test, Bill, Records, Letter) still work
