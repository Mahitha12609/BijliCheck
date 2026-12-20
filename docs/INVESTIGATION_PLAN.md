# Guided Investigation — Implementation Plan

> Historical UI branch document. For the integrated build and verification status see the [final report](FINAL_INTEGRATION_REPORT.md).

**Branch:** `feature/guided-investigation`
**Prepared:** 19 December 2026
**Scope:** Consumer-facing experience only — no billing, meter detection, or diagnosis logic changes.

---

## 1. Proposed Screen Flow

```
┌─────────────────────┐
│   Entry Point(s)    │  ← New "Investigate" tab in CameraScreen modes, or
│  "Why is my bill    │    link from Records → "Investigate high bill"
│   so high?"         │
└────────┬────────────┘
         ▼
┌─────────────────────┐
│ Step 1 —            │  Reuse BillScreen flow: capture new OR select saved.
│ Current Bill        │  Confirm dates / amount / units / utility / meter /
│                     │  multiplier / actual-vs-estimated. Allow unknowns.
└────────┬────────────┘
         ▼
┌─────────────────────┐
│ Step 2 —            │  List saved bills for same meter & register.
│ Previous Bill       │  Reject overlaps, dup periods, replacements.
│                     │  "No previous bill" is a valid path.
└────────┬────────────┘
         ▼
┌─────────────────────┐
│ Step 3 —            │  Show dated meter readings matching the bill period.
│ Meter Reading       │  Offer: use existing / capture new / type manually.
│ Evidence            │  Distinguish date-only from confirmed cut-off reads.
└────────┬────────────┘
         ▼
┌─────────────────────┐
│ Step 4 —            │  Simple toggles: more people home? new appliance?
│ Household Changes   │  more hours?  "Nothing changed"  "Unsure".
│                     │  Separate reduction wish from reported change.
└────────┬────────────┘
         ▼
┌─────────────────────┐
│ Step 5 —            │  One finding at a time, with confidence.
│ Diagnosis           │  Days vs. daily-rate split. Plausibility check.
│                     │  State every assumption. Never double-count.
└────────┬────────────┘
         ▼
┌─────────────────────┐
│ Step 6 —            │  One ranked action: verify meter / get actual read /
│ Next Action         │  check arrears / run time trial. Offer complaint
│                     │  only when evidence is reviewed and relevant.
└─────────────────────┘
```

Linear flow with back navigation at every step. No dead ends. Progress saved implicitly through the picked bill/reading records.

---

## 2. Existing Components Reusable AS-IS

| Component | Source file | What it does |
|---|---|---|
| `Page()` | `TruthScreen.kt` | Scrollable page shell, safe-padding, rule, bottom bar |
| `Actions()` | `ReviewScreen.kt` | Back + primary button bottom bar |
| `Entry()` | `ReviewScreen.kt` | Labeled text field with blank placeholder |
| `Choice()` | `BillScreen.kt` | Radio-button group (FlowRow) |
| `Heading()` | `BillScreen.kt` | Section heading with rule |
| `Fact()` | `ReviewScreen.kt` | Label–value row |
| `Hint()` | `TruthScreen.kt` | Explanatory note |
| `Problem()` | `TruthScreen.kt` | Red warning text |
| `DayEntry()` | `ReviewScreen.kt` | Date input with parsing |
| `YesNo()` | `BillScreen.kt` | Yes/no toggle |
| `Rule()` | `Look.kt` | Horizontal divider |
| `BlockButton`, `TextButton` | `Look.kt` | Primary and text buttons |
| `Tabs()` | `RecordsScreen.kt` | Tab container |
| `LinkRow()` | `RecordsScreen.kt` | Clickable link with subtitle |
| `Viewfinder()` | `CameraScreen.kt` | Camera + gallery capture |
| `MeterCheck()` | `ReviewScreen.kt` | Photo review with editable fields |
| `BillForm()` | `BillScreen.kt` | Bill detail form with all fields |
| `BillOutcome()` | `BillScreen.kt` | Bill verification results display |
| `RecordList()` | `RecordsScreen.kt` | Saved records list |
| `Look` object | `Look.kt` | Casing, Ink, Faded, Rule, Lcd, Lamp; Body, Note, Label, Title, Digits |

### Theme (Look.kt) — keep exactly as-is
```
Casing = #E7E4D8  (pale meter casing)
Ink    = #1F2620  (dark printed text)
Faded  = #585B4E  (secondary)
Rule   = #B4B09F  (dividers)
Lcd    = #B9C6A3  (selected state)
Lamp   = #B3261A  (errors / recording only)
```

---

## 3. Exact Files to Create or Modify

### New files

| File | Purpose |
|---|---|
| `app/src/main/kotlin/InvestigationScreen.kt` | All investigation step composables. Single-file module following the existing pattern (CameraScreen.kt is ~400 lines, TruthScreen.kt is ~410 lines). |

### Modified files

| File | Change | Risk |
|---|---|---|
| `CameraScreen.kt` | Add `Mode.INVESTIGATE` to the tab row alongside PHOTO / LED / BILL / null (Records). Route to `InvestigationEntry()` when selected. | Low — additive change to existing enum + `when` branch. |
| `RecordsScreen.kt` | Add "Investigate high bill" link to `RecordList()` below the existing Usage / Savings / Letter links. Route to `InvestigationEntry()`. | Low — new `LinkRow` entry. |
| `app/src/main/res/values/strings.xml` | ~25 new English strings for investigation steps, questions, findings labels, actions. | Low — add after last entry. |
| `app/src/main/res/values-hi/strings.xml` | ~25 matching Hindi translations. | Low — add after last entry. |

### NOT modified (backend-owned)

| File | Owner |
|---|---|
| `SavedRecords.kt` | Backend |
| `HomeUsage.kt` | Backend |
| `BillCheck.kt` | Backend |
| `TruthTest.kt` | Backend |
| `Letter.kt` | Backend |
| `billing/xray/BillXray.kt` | Backend |
| `billing/xray/Explanation.kt` | Backend |

---

## 4. Integration Contract (backend)

From the audit: *"Agree first on one immutable case result containing record IDs, periods, measured facts, estimates, missing evidence, confidence and one next action."*

I will work with a sealed interface in a shared backend file:

```kotlin
// In app/src/main/kotlin/BillInvestigation.kt (backend)

data class InvestigationInput(
    val currentBillId: String,
    val priorBillId: String?,
    val readingIds: List<String>,      // meter readings to use
    val householdChanges: HouseholdChanges
)

data class HouseholdChanges(
    val morePeople: Boolean? = null,    // null = unsure
    val newApplianceDescription: String? = null,
    val moreHoursPerDay: Boolean? = null,
    val nothingChanged: Boolean = false,
    val unsure: Boolean = false
)

sealed class InvestigationResult {
    data class Complete(
        val diagnosis: Diagnosis,
        val nextAction: NextAction
    ) : InvestigationResult()
    data class Incomplete(
        val reason: String,
        val missingEvidence: List<String>
    ) : InvestigationResult()
}

data class Diagnosis(
    val summary: String,                   // e.g. "36 extra units from higher daily use"
    val daysEffect: DaysBreakdown?,        // null if no prior bill
    val appliancesPlausible: Boolean?,     // null if no appliance change reported
    val confidence: Confidence,
    val findings: List<DiagnosisFinding>
)

data class DaysBreakdown(
    val priorDays: Int,
    val currentDays: Int,
    val priorUnits: BigDecimal,
    val currentUnits: BigDecimal,
    val extraFromDays: BigDecimal,
    val extraFromDailyUse: BigDecimal
)

data class DiagnosisFinding(
    val key: String,           // machine-readable, for testing
    val titleEn: String,
    val titleHi: String,
    val detailEn: String,
    val detailHi: String,
    val severity: FindingSeverity
)

enum class FindingSeverity { INFO, WARNING, CONCERN }

enum class Confidence { HIGH, MODERATE, LOW }

sealed class NextAction {
    data class VerifyMeter(val reason: String, val reasonHi: String) : NextAction()
    data class GetActualReading(val reason: String, val reasonHi: String) : NextAction()
    data class VerifyArrears(val reason: String, val reasonHi: String) : NextAction()
    data class ReduceRuntime(val suggestion: String, val suggestionHi: String) : NextAction()
    data class GatherEvidence(val what: String, val whatHi: String) : NextAction()
    data class FileComplaint(val pointIds: List<String>) : NextAction()
}
```

Until the backend delivers this, I will use a temporary stub returning a synthetic `Incomplete` result, so the UI can be built and tested end-to-end.

---

## 5. Screen-by-Screen Design

### Entry Point — InvestigationStart

- Title: "Why is my bill high?" / "मेरा बिल इतना ज़्यादा क्यों आया?"
- One-sentence explanation.
- Two options:
  1. "Start with my latest bill" — lists saved bills, newest first (reuse `LinkRow`)
  2. "Photograph a new bill" — launches existing `Viewfinder(Mode.BILL, …)`

### Step 1 — Bill Confirmation

- Reuse `BillForm()` from BillScreen.kt (the entire existing bill detail form).
- After saving, proceed automatically (the existing flow returns to capture; we change the callback).
- Saved bills skip the form and show a summary card.
- "Continue" button at bottom.

### Step 2 — Previous Bill Selection

- Filter saved bills: same serial (via `plainSerial`), earlier end date, non-overlapping.
- Show each as: "Bill up to 15 Oct 2026 — ₹1,240, 312 units"
- "No previous bill" option at top (not hidden).
- Selection is confirmed with a tick and proceeds.

### Step 3 — Meter Reading Evidence

- Show readings that match the selected meter and fall within/near the bill period.
- Each reading: date, kWh value, whether at cut-off or approximate.
- "Use this reading" / "Take a new photo" / "Type reading manually"
- Reuse `MeterCheck()` for new photos.
- Manual entry: one `Entry()` field for kWh + `DayEntry()` for date.

### Step 4 — Household Changes

Four simple toggles using existing `Choice()` / `YesNo()` patterns:
1. "More people stayed at home than usual?" — Yes / No / Unsure
2. "Added a new appliance?" — Yes → text field for what / No / Unsure
3. "Used appliances for more hours a day?" — Yes / No / Unsure
4. "Nothing changed" — Yes → skip rest

Plus optional: "I could run ___ for ___ fewer hours a day" (kept separate from reported change).

### Step 5 — Diagnosis

- If `Incomplete`: show what evidence is missing in clear language.
- If `Complete`:
  1. Summary headline (e.g. "84 extra units, 48 from longer billing period, 36 from higher daily use")
  2. Days breakdown table (prior days vs. current days, daily rate comparison)
  3. Plausibility check on household changes (if any)
  4. Each `DiagnosisFinding` as a card with severity colour (INFO = Ink, WARNING = Faded, CONCERN = Lamp)
  5. Confidence indicator: "High confidence" / "Moderate" / "Low — more evidence needed"
- Every assumption is stated in `Hint` text.

### Step 6 — Next Action

- One primary action, displayed prominently.
- "What to do now" heading.
- Action-specific guidance text.
- Secondary actions listed below as `TextButton` links.
- "Save this result" button stores the investigation output.

---

## 6. Integration Points

| Integration | How |
|---|---|
| **Bill capture** | Reuse `Viewfinder(Mode.BILL, R.string.hint_bill, …)` and `BillForm()` from CameraScreen.kt / BillScreen.kt. InvestigationScreen wraps them as a step. |
| **Meter photo capture** | Reuse `Viewfinder(Mode.PHOTO, R.string.hint_photo, …)` and `MeterCheck()` from CameraScreen.kt / ReviewScreen.kt. |
| **Gallery** | Inherited automatically through Viewfinder → Gallery flow. |
| **Records** | Pull `SavedRecords` from the existing store. Pass to InvestigationScreen. |
| **Diagnosis** | Call `BillInvestigation.investigate(input)` on IO dispatcher. Render result. |
| **Letter** | Reuse existing `Letters()` composable but with pre-selected complaint points from the investigation result. |
| **Strings** | Follow existing `stringResource()` pattern. Hindi strings in `values-hi/strings.xml`. |

---

## 7. Implementation Risks

| Risk | Mitigation |
|---|---|
| **Backend contract not ready** | Build UI against a stub that returns synthetic `Incomplete`. All UI code is contract-agnostic — it renders whatever `InvestigationResult` it receives. Swap stub for real implementation when available. |
| **CameraScreen.kt growing too large** | InvestigationScreen.kt is a separate file. CameraScreen.kt only gets one new mode enum entry + routing branch (~10 lines). |
| **Small-screen overflow** | All steps use `verticalScroll`. The existing 210dp bill photo height is preserved. Hindi labels reflow in FlowRow automatically. |
| **Navigation state loss** | Use `rememberSaveable` for per-step state (existing pattern throughout the app). The investigation ID (bill + prior bill + readings) is the saveable key. |
| **Offline breakage** | No network permissions in manifest. All data is local file I/O. No new permissions needed. |
| **Back-navigation loops** | `BackHandler` at each step returns to the previous step. Deep back from Step 5 goes to Step 4, etc. Existing pattern from TruthTest (8-step linear back). |
| **Hindi translation quality** | Follow existing Hindi patterns in `values-hi/strings.xml`. All 310 existing strings have Hindi counterparts. Use the same translator/pattern. |
| **Breaking existing flows** | All new code is additive. Existing modes (PHOTO, LED, BILL, Records) are untouched except for one routing branch in CameraScreen.kt. |

---

## 8. What This Plan Does NOT Do

- No billing algorithm changes (backend)
- No meter detection accuracy changes (backend)
- No pulse/truth-test logic changes (backend)
- No tariff rate changes (billing owner)
- No new permissions
- No network calls
- No Material 3 migration
- No Compose Navigation introduction
- No database / Room introduction
- No new dependencies

---

## 9. Estimated String Keys Needed (~25 new)

```
investigate_tab           — "Investigate" / "जाँच"
investigate_title         — "Why is my bill high?"
investigate_note          — "Compare two bills, your own readings, and what changed at home."
investigate_new_bill      — "Photograph a new bill"
investigate_saved_bill    — "Use a saved bill"
step_current_bill         — "Step 1 of 6: Current bill"
step_prior_bill           — "Step 2 of 6: Previous bill"
step_readings             — "Step 3 of 6: Meter readings"
step_changes              — "Step 4 of 6: What changed"
step_diagnosis            — "Step 5 of 6: Diagnosis"
step_action               — "Step 6 of 6: Next step"
prior_bill_none           — "No previous bill"
prior_bill_select         — "Select a bill from before this one"
reading_use               — "Use this reading"
reading_new_photo         — "Take a new meter photo"
reading_type              — "Enter reading manually"
change_people             — "More people at home than usual?"
change_appliance          — "Added a new appliance?"
change_hours              — "Used appliances more hours a day?"
change_none               — "Nothing changed — usage is the same"
change_unsure             — "Not sure"
change_appliance_what     — "What appliance?"
reduce_trial              — "I could run this for fewer hours"
confidence_high           — "High confidence"
confidence_moderate       — "Moderate confidence"
confidence_low            — "Low — more evidence would help"
days_breakdown            — "How the increase breaks down"
diagnosis_summary         — "What this means"
action_title              — "What to do now"
save_investigation        — "Save result"
no_prior_bill_warning     — "Without a previous bill, the increase cannot be measured. Save this bill and compare the next one."
```
