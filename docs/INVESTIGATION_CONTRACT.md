# High-bill investigation contract v1

The engine lives in `app/src/main/kotlin/BillInvestigation.kt` in the existing app module. The following Kotlin declarations define the public API. The engine owner supplies them. UI code should import them without creating duplicates.

```kotlin
package bijlicheck.vision.records

import bijlicheck.vision.bill.BillResult
import java.math.BigDecimal
import java.time.LocalDate

data class UsageChange(
    val appliance: String,
    val watts: BigDecimal,
    val previousHoursPerDay: BigDecimal,
    val currentHoursPerDay: BigDecimal,
    val days: Int
)

data class InvestigationInput(
    val current: SavedBill,
    val previous: List<SavedBill> = emptyList(),
    val readings: List<MeterReading> = emptyList(),
    val tests: List<SavedTest> = emptyList(),
    val changes: List<UsageChange> = emptyList()
)

data class BillPeriod(
    val id: String, val from: LocalDate, val to: LocalDate,
    val days: Long, val kWh: BigDecimal, val dailyKWh: BigDecimal,
    val payable: BigDecimal
)

enum class Cause {
    CONSUMPTION, LONGER_PERIOD, TARIFF_CHANGE, ARREARS, ADDITIONAL_CHARGES,
    BILL_DISCREPANCY, METER_SCREENING, HOUSEHOLD_CHANGE, INSUFFICIENT_EVIDENCE, STABLE
}
enum class Confidence { OBSERVED, POSSIBLE, UNKNOWN }
enum class NextAction {
    VERIFY_READING, CHECK_RECEIPT, CHECK_TARIFF, REPEAT_TEST,
    COMPARE_DAILY_USE, ADD_PREVIOUS_BILL, CONFIRM_METER, COMPLETE_BILL,
    REVIEW_CHARGES, MONITOR
}

data class InvestigationFinding(
    val cause: Cause, val confidence: Confidence, val evidence: String,
    val limitation: String, val action: NextAction, val sourceIds: List<String>
)

data class InvestigationResult(
    val current: BillPeriod?, val previous: BillPeriod?,
    val extraDaysKWh: BigDecimal?, val paceChangeKWh: BigDecimal?,
    val billCheck: BillResult?, val findings: List<InvestigationFinding>,
    val nextAction: NextAction
)

fun investigate(input: InvestigationInput): InvestigationResult
```

## Existing types and interaction

- SavedBill(id, entry), MeterReading(id, serial, at, kwh, leftOut) and SavedTest are the existing types in bijlicheck.vision.records.SavedRecords.kt (file SavedRecords.kt, package bijlicheck.vision.records). BillEntry, BillField and BillResult are in bijlicheck.vision.bill. Use user-reviewed data, never raw OCR suggestions. A saved ID is the local filename stem, not the meter serial. For unsaved input assign a distinct temporary ID. Do not use it as a file path.
- Read SavedRecords on Dispatchers.IO. Accept a user-selected current bill. Pass the earlier history or just a selected comparison bill. The engine ignores the current ID and selects the nearest eligible prior period. Different utilities or absent/mismatched serials cannot be joined. This version assumes one import register per meter. Do not pass records spanning known replacement or register changes. Dates use Asia/Kolkata, with days measured from FROM to TO, excluding TO for consumption duration. Both boundary observations can support a reading comparison.
- Provide positive input watts, hours from 0 to 24 and affected days within the current bill. Use previous observed hours, never the savings target. Missing history is an empty list. Unknown amounts are absent, never assumed zero. All kWh and INR values use BigDecimal. A null comparison or metric means unavailable. Signed extraDaysKWh is prior daily use times the difference in days. paceChangeKWh is the remaining change. Appliance estimates overlap this remainder.
- Call the synchronous, deterministic, offline function on Dispatchers.Default. It performs no IO. Recompute after edits. The result always has at least one finding, most urgent first. OBSERVED describes recorded facts only. No finding certifies a meter. Evidence and limitation are English fallback text. Use cause, confidence and action for localised labels and actions. Keep limitations visible. Use billCheck for the existing detailed breakdown. Source IDs refer to local evidence, never automatic attachments.

```kotlin
val input = withContext(Dispatchers.IO) {
    InvestigationInput(selected, records.bills(), records.readings(), records.tests(), changes)
}
val result = withContext(Dispatchers.Default) { investigate(input) }
```

## UI ownership and persistence

Claude Code owns screen state, translations, navigation and controls. Map VERIFY_READING to rechecking dates, serial and readings, CHECK_RECEIPT to reconciling old dues, CHECK_TARIFF to verifying category and dated rules with the utility, REPEAT_TEST to a safe repeat or official test, COMPARE_DAILY_USE to a seven-day usage log, ADD_PREVIOUS_BILL to selection/import, CONFIRM_METER to correcting identity, COMPLETE_BILL to field review, REVIEW_CHARGES to the itemised comparison and MONITOR to the next reading.

Keep existing private properties files and media unchanged. Reuse confirmed bills, readings, exclusions and screening records. No new database, network access, analytics or permissions. Household changes are per-case session inputs. Round 2 permits an explicit local AppliancePreset (name, watts, hours) via SavedRecords.preset and updatePreset, keyed by known meter and utility. Null deletes the preset. Reuse requires user action and fresh current hours and days. Never read or write a preset in the sample. Clear them when switching cases. Do not persist findings, invent inputs or silently reuse answers across meters. No automatic complaint, sharing or file deletion.
