# BijliCheck Final UI Review — Quality & Readiness Assessment

**Date:** 19 December 2026  
**Branch:** `feature/guided-investigation`  
**Reviewer:** Independent audit of D:\BijliCheck-UI  
**Scope:** Read-only review of source code, UI implementation, and integration readiness. No modifications made.

---

## 1. Executive Summary

The BijliCheck application is an ambitious offline-first Android app that lets Indian households photograph electricity meters and bills, verify charges against published tariffs, screen meter accuracy via LED pulse counting, generate bilingual complaint letters, and — with the new guided investigation workflow — understand why a bill is high.

**Overall assessment:** The application has genuine utility and a disciplined architecture (local-only, no network permissions, file-based persistence). However, the evidence-level audit (FINAL_AUDIT.md) has identified several critical defects that must be resolved before the application is ready to demonstrate at a hackathon. The new investigation UI is a scaffold awaiting the real diagnosis engine from the backend workspace. The app is NOT ready for a live demo without resolving P0 issues.

---

## 2. Critical Functional Defects (P0)

### 2.1 Meter screening idle-blink detection falsely creates strong complaint evidence

**Files:** `TruthTest.kt:99-105`, `Letter.kt:51-59`  
**Defect:** `checkOff` returns `BLINKING` for any count with more than 1 pulse lasting 50+ seconds, including `UNSURE` timing. `Letter.points` then marks all `Off.BLINKING + mainSwitch=true` tests as `strong=true` (auto-selected). This means an uncertain pulse count with a main switch off becomes preselected strong evidence that "the meter is counting power your home is not using."

**Impact:** A user filming 60 seconds with 2 uncertain pulses and the main switch off gets a definitive fault claim. The app tells them the meter is defective, and this is preselected in the complaint letter.

**Test confirmation:** `TruthTestTest.kt` explicitly maps 1 uncertain pulse → QUIET, 2 → BLINKING, confirming the current design.

### 2.2 Unmatched meter tests appear in complaint letters for wrong bills

**Files:** `Letter.kt:31-79`  
**Defect:** `points()` accepts all saved tests without filtering by the selected bill's meter serial or billing period. Line 48 iterates over ALL `tests`, not just those matching the bill. A HIGH verdict on meter B gets attached to meter A's complaint letter.

**Impact:** A complaint about a Maharashtra bill from October can include a meter test result from a different meter filmed in November.

### 2.3 "No mistake found" headline hides unchecked items

**Files:** `BillScreen.kt:262-269`  
**Defect:** In `BillOutcome`, the title is chosen as `result_right` whenever `result.right.isNotEmpty()`, even when `result.unchecked` also has items. A user with 1 match and 10 unchecked items sees "No mistake found."

**Impact:** Misleading confidence. The bill outcome can report a clean result while ignoring charges the app cannot verify (fuel adjustment, taxes, other charges).

### 2.4 Provisional tariff rates displayed as confident

**Files:** `BillCheck.kt:178-199`, `HomeUsage.kt:133-136`  
**Defect:** `checkBill` groups sub-paisa differences with matches (line 191: `difference.abs() < PAISA` → `right.add(line)`). `HomeUsage.Result.money` calculates rupee estimates even when `UP_START_UNCONFIRMED`, `AP_RATES_UNCONFIRMED`, or `MH_RATE_CONFLICT` are present. The savings hint says "published rates" without the qualification.

**Impact:** A user in Uttar Pradesh sees "You would save ₹X" with unconfirmed UP rates. Andhra Pradesh rates are based on two unofficial websites and one September bill with no traceable official slab sources.

### 2.5 Investigation preview engine is a stub with hardcoded assumptions

**Files:** `InvestigationPreview.kt:81-178`  
**Defect:** The `investigate()` function is a preview adapter, not the real engine. It only runs period comparisons and arrears checks — no bill verification, no meter test analysis (it checks `belongsTo` but only reports inconclusive results), no proper reading comparison. The `BillInvestigation.kt` has not yet been merged.

**Impact:** The investigation shows results but they are simplified and deterministic. The real diagnosis engine could produce different findings.

### 2.6 Manual reading entries generate non-persistent synthetic IDs

**Files:** `InvestigationScreen.kt:470-497`  
**Defect:** `ManualReadingEntry` generates `"manual-${System.currentTimeMillis()}"` as an ID but never stores the reading as a persistent meter record. The reading cannot be used after app restart, reopened in the Records screen, or referenced in a complaint letter.

### 2.7 Investigation results are not persisted

**Files:** `InvestigationScreen.kt:117-155`  
**Defect:** All investigation state (`result`, `currentBill`, `priorBill`, `readingIds`, `changes`) is held in `rememberSaveable` only. `result` is a data class not persisted to disk. On app restart, the user must re-run the entire investigation.

### 2.8 Gallery copy stream has no byte cap

**Files:** `Gallery.kt` (unexamined copy loop), FINAL_AUDIT.md §57  
**Defect:** The stream copy loop that imports gallery files has no byte limit. A very large file from the gallery could exhaust storage or memory.

---

## 3. Incomplete Interactions & Navigation Issues (P1)

### 3.1 Camera-first launch is confusing for new users

**Files:** `CameraScreen.kt:85-86`  
**Defect:** On first launch, `mode` defaults to `Mode.PHOTO`, showing the camera viewfinder. A new user sees a camera feed without understanding what the app does. The mode tabs (Meter Photo, Meter Test, Bill, Investigate, Records) scroll horizontally and "Records" can be off-screen.

**Impact:** Non-technical users may not discover the full feature set. The app asks users to "pick a tool before understanding the problem."

### 3.2 Investigation cannot handle unknown bill fields

**Files:** `InvestigationScreen.kt:84-88`, `InvestigationPreview.kt:87-95`  
**Defect:** `periodOf` requires valid FROM/TO dates and UNITS and PAYABLE amounts. If the bill entry has missing fields (allowed for incomplete bills), the investigation returns `INSUFFICIENT_EVIDENCE` rather than working with partial data. The `BillEntry.ready` property requires all fields except those the user can leave blank.

### 3.3 No "Help me find this" for multiplier and load

**Files:** `BillScreen.kt:198` (field_load), `BillScreen.kt:209` (field_multiplier)  
**Defect:** The bill form asks for "Multiplying factor, MF" and "Sanctioned load, kW" without context-sensitive help explaining where on the physical bill these appear or how to identify them. Many household users don't know their sanctioned load.

### 3.4 Savings page uses "All together" as a sum not a specific savings

**Files:** `RecordsScreen.kt:300`  
**Defect:** `plan.together` shows the sum of all individual appliance savings, which double-counts if appliances overlap in use. The existing note says "Before taxes, using the published rates" but doesn't clarify this is a theoretical maximum, not an achievable combined saving.

### 3.5 No flow from diagnosis to complaint letter

**Files:** `InvestigationScreen.kt:701-707`  
**Defect:** The action step shows a hint "Review the evidence before filing a complaint" but provides no button or link to actually start a complaint letter from the investigation findings. The user must exit the investigation, navigate to Records, then open Letters separately.

### 3.6 Bill photo height is fixed at 210dp — may crop important detail

**Files:** `BillScreen.kt:118`  
**Defect:** The bill photo box is `Modifier.height(210.dp)` with `ContentScale.FillWidth`. A long bill (common for some DISCOMs) or a bill with small print becomes unreadable in this thumbnail. The user can scroll it but the fixed height means they see only a strip at a time.

### 3.7 No investigation result export or sharing

**Files:** `InvestigationScreen.kt`  
**Missing:** There's no way to share, print, or save the investigation findings as a standalone record. The user sees the result but cannot show it to a family member, electrician, or electricity company staff.

---

## 4. Usability for Ordinary Indian Households (P1)

### Strengths

- **Offline-first**: Works without internet. No data leaves the phone. This respects both privacy and the reality of intermittent connectivity in many Indian households.
- **Bilingual fully**: All 407+ string keys have both English and Hindi translations. Letter generation, diagnosis findings, actions, and household change questions are all bilingual.
- **No account required**: The app works immediately — no registration, no login, no OTP.
- **Gallery fallback**: Photos and videos can come from the gallery, so the app works even without camera permission.
- **Safety warnings**: The meter test contains explicit safety warnings in both languages (don't open/touch the meter, don't switch off if someone depends on a medical device).
- **Complaint escalation ladder**: The Letter screen shows the 4-step grievance escalation path (1912 helpline → office → consumer forum → Electricity Ombudsman).

### Weaknesses

- **Technical vocabulary**: Terms like "imp/kWh", "wheeling charges", "multiplying factor", "slab crossing" assume technical literacy. While the Hindi translations exist, the concepts remain technical.
- **No voice or audio guidance**: The proposal mentions "Ask BijliCheck and Hindi voice" as a capability, but it is marked MISSING in the audit. Non-literate or semi-literate users cannot use the app without reading ability.
- **Small text by default**: Body text is 16sp, notes are 14sp — adequate for younger users but small for elderly household decision-makers.
- **Horizontal-scrolling tabs**: The mode tabs use `horizontalScroll`. On first use, "Records" and the new "Investigate" tab are hidden right of the initial view.
- **No tutorial or onboarding**: The first screen is a camera viewfinder. Users discover features by tapping through tabs and labels.
- **No undo for leaveOut**: Once a meter reading is marked as left out, the user must tap it again to restore it. No confirmation dialog.
- **Keyboard covers form fields**: The bill form has ~25 fields in a scrollable column. On small screens with the keyboard open, the user must scroll extensively.

---

## 5. Diagnostic Claims & Privacy Analysis

### 5.1 Misleading diagnostic language

| Claim | Where | Issue |
|---|---|---|
| "The meter may be running fast" | `TruthScreen.kt:173`, `R.string.high_title` | `VERDICT.HIGH` requires metered > high × 1.10. The 10% outer band and IEC assumptions (90-105% of rated power) are reasonable for a screening test, but the framing "may be running fast" can be interpreted as a definite finding. |
| "No mistake found" | `BillScreen.kt:108`, `R.string.result_right` | When any items match, even with many unchecked, this headline implies a clean bill. |
| "High confidence — based on confirmed records" | `R.string.confidence_high` | The investigation preview engine never produces findings with `OBSERVED` confidence tagged as confirmed in the real sense — it only marks things as OBSERVED when comparing periods, which requires correct FROM/TO dates. |
| "Before taxes, using the published rates for your connection" | `R.string.savings_hint` | UP and AP rates are unconfirmed. The hint doesn't qualify this. |
| "This is a screening test" | `R.string.not_official` | Present on the result screen but not on the VERDICT.HIGH heading itself. Users may skip the fine print. |

### 5.2 Privacy

**Strengths:**
- Internet permission removed from manifest (`tools:node="remove"`).
- ML Kit usage reporting service removed.
- App backup disabled (`android:allowBackup="false"`).
- Photos stay in private app storage (`files/evidence`).
- Letters never sent by the app — user must share via ACTION_SEND or print.
- Bill photos default to unticked in complaint letters (showing name/address).
- GPS location is optional and only requested when user taps "Add place."

**Concerns:**
- Photos retain EXIF data (location, timestamp). The app reads but doesn't strip EXIF.
- Test records can store GPS coordinates in `.properties` files.
- Letters containing consumer number and name leave the phone via user-chosen sharing channels.
- No in-app data erasure workflow. Users must manually clear app data or delete files through a file manager.
- No encryption of saved evidence at rest.
- `docs/billing/reference/tariffs.json` says `production_enabled: false` — a JSON metadata field that doesn't affect the APK but could confuse reviewers.

---

## 6. Missing Hindi Translations

All 407+ base string keys have Hindi translations. The translation quality is functional (technical accuracy) with some stylistic qualities that fall short of native fluency for some Northern Indian dialects. Key observations:

- **Technically accurate**: Meter terminology is correct (`बिजली का मीटर`, `मीटर जाँच`, `स्वीकृत भार`).
- **Some phrases are literal**: "पल्स, imp/kWh" uses the English abbreviation without explanation. "wheeling charges" becomes "वहन शुल्क (wheeling)" — keeping the English in parentheses.
- **Formal register**: The letter templates use respectful Hindi (`कृपया`, `सेवा में`) appropriate for official correspondence.
- **No regional variations**: Hindi translations use standard Devanagari Hindi. Users who speak Bhojpuri, Marwari, Haryanvi, or other regional languages may find the formal register unfamiliar.
- **No Urdu/Persian alternatives**: Common electricity-bill vocabulary in North India often uses Urdu-origin words (e.g., `बक़ाया` vs. `बकाया`). The translations use Sanskrit-derived Hindi.

**Specific missing items:**
- Step labels in the investigation say "चरण 1: मौजूदा बिल" but the investigation UI renders them as English "Step 1 of 6: Current bill" from the English strings file. The Hindi equivalent strings exist in `values-hi/strings.xml` but the code references `R.string.inv_step_current` which should resolve to the correct locale.
- Investigation step headings in `InvestigationScreen.kt` always reference English string IDs (lines 316, 328, 384) — the locale resolution depends on the device language setting, which is correct behavior.

---

## 7. Evaluation from iQOO Builders Cup Judge's Perspective

### Judging criteria mapping

| Criterion | Assessment | Score rationale |
|---|---|---|
| **Problem Relevance** | HIGH | Electricity bill shock is a universal Indian middle-class pain point. ~300 million domestic electricity consumers. DISCOM billing errors are well-documented. No mainstream offline app addresses this. |
| **Technical Innovation** | MEDIUM | Local ML Kit for meter OCR + custom 7-segment digit recognition + LED pulse counting from video + tariff verification engine is technically impressive for a student team. But the pulse counting method (brightness threshold + temporal correlation) is straightforward computer vision. |
| **Implementation Completeness** | LOW-MEDIUM | The app does many things but nothing end-to-end with high confidence. The investigation flow is a UI scaffold. The billing engine has unconfirmed rates for 2 of 3 states. The meter test cannot prove 10% repeatability. Physical device testing is absent. |
| **User Experience** | MEDIUM | The meter-inspired design is distinctive and memorable. Tab navigation is functional but not discoverable. All text is bilingual. But the app is form-heavy, expects technical literacy, and has no onboarding. |
| **Privacy & Ethics** | HIGH | Offline-first, no network permission, no account, no cloud, local-only ML. Explicit safety warnings. Complaint letters never auto-sent. Bill photo default-unticked. These are genuinely good decisions. |
| **Scalability** | LOW | Adding a new DISCOM requires coding new tariff classes. Adding a new language requires manual translations. No content management system. File-based persistence won't scale to thousands of records. |
| **Presentation Ready** | LOW | Multiple P0 defects. No physical device validation. Zero instrumented tests executed. Preview engine, not real diagnosis. No demo data or sample mode. |

### Top 15 selection risk factors

1. **P0 defects visible in live demo**: The claim "No mistake found" when items are unchecked, or a "strong" meter fault from uncertain pulses, would be instantly disqualifying if a judge asks to see a real result.
2. **Multiple unconfirmed rate schedules**: Tariff accuracy is foundational to the bill-checking claim. UP and AP rates being unconfirmed undermines confidence in the entire billing module.
3. **No physical device evidence**: All 93 unit tests pass, but zero instrumented tests have run on a real Android device. Judge questions about "Has this been tested on a real phone?" cannot be answered affirmatively.
4. **Preview engine, not real diagnosis**: If a judge asks "Show me how you diagnose a high bill," the flow works but the diagnosis is from a stub, not the real diagnosis engine.
5. **Gap between proposal and implementation**: The proposal describes 12 capabilities; the audit matrix shows most as "Partially implemented." The gap between ambition and delivery may hurt.
6. **Competing apps exist**: The Google Play Store has several electricity bill checkers (though most require internet). Judges may compare against production apps.

### What a judge would praise

- The privacy design (no network permission, local-only) — genuinely uncommon.
- The bilingual letter generation with embedded evidence photos — impressive.
- The 7-segment digit reader (custom, not off-the-shelf) — shows domain awareness.
- The tariff verification engine with three states — significant research effort.
- The meter-inspired design system (casing beige, ink dark, LCD green, lamp red) — memorable and fitting.

### What a judge would criticize

- "Why can't I see a complete diagnosis of why my bill went up?"
- "How do I know these tariff rates are correct?"
- "Have you tested this with real meters and real bills?"
- "What happens when the light is dim or the meter is in a box?"
- "How do I share this with my electricity company?"

---

## 8. Recommendations Classified by Priority

### P0 — Must fix before demonstration

| # | Issue | Files | Fix |
|---|---|---|---|
| P0.1 | **Uncertain idle-blink → strong evidence** | `TruthTest.kt:99-105`, `TruthTestTest.kt`, `Letter.kt:51-59` | Require `Timing.STEADY` (not UNSURE or SHAKY) for BLINKING with main switch. Add `checkOff` for `MAIN_SWITCH_BLINKING_STEADY` vs `MAIN_SWITCH_BLINKING_UNCERTAIN`. Never auto-select uncertain results as strong. |
| P0.2 | **Cross-meter test evidence** | `Letter.kt:31-79`, `Letter.points()` | Filter tests by the bill's meter serial and billing period before creating complaint points. Call `SavedTest.belongsTo(bill.entry)` for every test. |
| P0.3 | **"No mistake found" hides unchecked** | `BillScreen.kt:262-269` | Show counts: "Checked N items, M match, K still unknown." Never headline "No mistake found" when unchecked items exist. |
| P0.4 | **Tariff uncertainty surfaced** | `BillCheck.kt:178-199`, `HomeUsage.kt:133-136`, `BillScreen.kt` | Add `PROVISIONAL` status for UP and AP calculations. Show "Estimates use unconfirmed rates" label. Suppress rupee savings when rates are unconfirmed — show units only. |
| P0.5 | **Real diagnosis engine integration** | `InvestigationPreview.kt` → `BillInvestigation.kt` | Merge BillInvestigation.kt. Remove preview stub. Wire real `investigate()` into `InvestigationScreen.kt`. Run all three acceptance examples from the audit. |
| P0.6 | **Physical device validation** | Test APK on real phone | Complete the device testing checklist. Record results. Fix any crashes, ANRs, or layout issues on a real device before the demo. |

### P1 — Important for quality perception

| # | Issue | Files | Fix |
|---|---|---|---|
| P1.1 | **Manual reading persistence** | `InvestigationScreen.kt:470-497` | Save manual readings through `CaptureStore` as proper meter records with `.properties` files. Replace synthetic IDs with real record IDs. |
| P1.2 | **Investigation result persistence** | `InvestigationScreen.kt`, `SavedRecords.kt` | Save investigation results as serializable records in the evidence folder. Allow reopening previous investigations. |
| P1.3 | **Investigation → Complaint letter bridge** | `InvestigationScreen.kt:701-707` | Add "File a complaint" button on the action step that pre-selects relevant complaint points based on investigation findings. |
| P1.4 | **First-launch experience** | `CameraScreen.kt:85-86`, `MainActivity.kt` | When `SavedRecords` is empty, show a welcome screen with "What would you like to do?" options (Photograph bill, Photograph meter, Investigate high bill). Don't default to camera. |
| P1.5 | **Bill photo height adaptability** | `BillScreen.kt:118` | Make bill photo height adaptive or offer an expand/collapse toggle. A 210dp fixed height is too small for some bill layouts. |
| P1.6 | **Confidence qualifiers everywhere** | `BillScreen.kt`, `TruthScreen.kt`, `RecordsScreen.kt` | Add consistent "This is not certified/official" qualifiers on all result screens. The disclaimer exists only on meter test results. |
| P1.7 | **Stream copy byte cap** | `Gallery.kt` (import loop) | Add a byte limit (~200MB) to the stream copy that imports gallery files, with an error message if exceeded. |
| P1.8 | **Keyboard-aware bill form** | `BillScreen.kt` | Add `imePadding()` or adjust scroll when keyboard opens on small screens. Test with Hindi keyboard (InScript/Google Indic). |

### P2 — Nice to have

| # | Issue | Files | Fix |
|---|---|---|---|
| P2.1 | **Onboarding/tutorial** | New `WelcomeScreen.kt` | Add a 3-screen onboarding flow (What this app does → Privacy promise → Quick start). Show on first launch only. |
| P2.2 | **Demo data mode** | New `DemoData.kt` | Include pre-loaded sample data (synthetic bill, readings, meter test) so the investigation flow is demoable without capturing real data. |
| P2.3 | **Data erasure controls** | `RecordsScreen.kt` | Add "Delete all my data" option with confirmation dialog. |
| P2.4 | **EXIF stripping** | `Gallery.kt`, image save path | Strip EXIF location data from photos when saving to evidence folder. Keep only the date. |
| P2.5 | **In-app help for technical terms** | `BillScreen.kt`, `TruthTest.kt` | Add (?) icons next to "imp/kWh", "multiplying factor", "wheeling charges" with tooltip explanations. |
| P2.6 | **Voice input for readings** | New `VoiceInput.kt` | Use Android's built-in speech recognition for entering kWh readings. No cloud dependency. |
| P2.7 | **Screen reader audit** | All Compose screens | Add `contentDescription` to all interactive elements. Test with TalkBack. Add focus order and grouping. |
| P2.8 | **Regional language expansion** | New `values-mr/`, `values-te/`, `values-ta/` | Marathi, Telugu, Tamil translations for Maharashtra, Andhra Pradesh, and Tamil Nadu users. |

---

## 9. Implementation Completeness Matrix (from source code inspection)

| Feature | Source Evidence | Status |
|---|---|---|
| Camera photo capture (meter) | `CameraScreen.kt`, `Viewfinder()` | IMPLEMENTED |
| Camera video capture (LED test) | `CameraScreen.kt`, `LiveCamera()` | IMPLEMENTED |
| Gallery import (photo/video) | `Gallery.kt`, `bringIn()` | IMPLEMENTED |
| Meter label OCR (ML Kit) | `MeterReader.kt`, `PhotoText.kt` | IMPLEMENTED |
| 7-segment kWh digit reader | `SegmentDisplay.kt` | IMPLEMENTED |
| LED pulse counting | `PulseCounter.kt`, `RedFlashes.kt` | IMPLEMENTED |
| Bill OCR (ML Kit) | `BillPage.kt`, `PhotoText.kt` | IMPLEMENTED |
| Bill verification (MSEDCL) | `BillCheck.kt`, `Msedcl.kt` | IMPLEMENTED (published rate conflict noted) |
| Bill verification (UPPCL) | `BillCheck.kt`, `Uppcl.kt` | PARTIAL (unconfirmed rates) |
| Bill verification (APEPDCL) | `BillCheck.kt`, `Apepdcl.kt` | PARTIAL (unofficial sources) |
| Meter screening test | `TruthTest.kt`, `TruthScreen.kt` | IMPLEMENTED (with P0 defects) |
| Bilingual complaint letters | `Letter.kt`, `LetterScreen.kt` | IMPLEMENTED |
| Usage tracking from photos | `HomeUsage.kt`, `RecordsScreen.kt` | IMPLEMENTED |
| Savings calculator | `RecordsScreen.kt`, `SavingPlan` | IMPLEMENTED |
| Guided investigation UI | `InvestigationScreen.kt` | IMPLEMENTED (UI scaffold) |
| Investigation diagnosis engine | `InvestigationPreview.kt` → `BillInvestigation.kt` | STUB (awaiting merge) |
| Meter replacement audit | Proposal capability 2 | MISSING |
| PDF/SMS bill intake | Proposal capability 3 | MISSING |
| Prepaid guard | `billing/prepaid/` | IMPLEMENTED (excluded from APK) |
| Disconnection rights | `billing/rights/` | IMPLEMENTED (excluded from APK) |
| News/rule radar | Proposal capability 10 | MISSING |
| Voice assistant | Proposal capability 11 | MISSING |
| Tenant/solar/family modes | Proposal capability 12 | MISSING |
| Physical device validation | Android instrumented tests | NOT EXECUTED |
| Accessibility (TalkBack) | Manifest + Compose semantics | PARTIAL (basic semantics, no audit) |

---

## 10. Build & Test Status

From the FINAL_AUDIT.md and verification:

| Check | Result |
|---|---|
| **Compile** | PASSED — `compileDebugKotlin` |
| **App unit tests** | 93 passed, 0 failed |
| **Billing unit tests** | 5 passed, 0 failed |
| **Lint** | 0 errors, 50 warnings |
| **APK** | `app-debug.apk` produced (~52 MB debug, unsigned) |
| **Instrumented tests** | 0 executed (no device connected) |
| **Offline rebuild** | PASSED (warm cache) |
| **Desktop letter test** | PASSED (English + Hindi, 3 pages each) |
| **Reference data checks** | PASSED (4/4 in check.py) |
| **PrepaidGuard/Rights standalone** | PASSED (outside Gradle source sets) |

---

*This review is based on source code analysis of the `feature/guided-investigation` branch at D:\BijliCheck-UI. No modifications were made. No test results or performance statistics were invented.*
