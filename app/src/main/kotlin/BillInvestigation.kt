package bijlicheck.vision.records

import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.BillResult
import bijlicheck.vision.bill.Line
import bijlicheck.vision.bill.OwnReading
import bijlicheck.vision.bill.checkBill
import java.math.BigDecimal
import java.math.RoundingMode

/** Augments the result from [investigate] with tariff verification via [checkBill].
 *  Call this after [investigate] when the bill is ready for deep checking. */
fun InvestigationResult.withBillCheck(input: InvestigationInput): InvestigationResult {
    val bill = input.current.entry
    if (!bill.ready) return this

    val billCheck: BillResult = try {
        val ownReadings = input.readings
            .filter { !it.leftOut && it.serial != null && it.serial.meterKey() == bill.meterKey }
            .mapNotNull { r ->
                r.serial?.let { OwnReading(it, r.at.indiaDate(), r.kwh, r.id) }
            }
        checkBill(bill, input.current.id, ownReadings)
    } catch (_: Exception) {
        return this // checkBill failed — return base result as-is
    }

    val extraFindings = mutableListOf<InvestigationFinding>()
    val ids = listOf(input.current.id)

    for (line in billCheck.wrong) {
        if (line is Line.Engine) {
            extraFindings.add(InvestigationFinding(
                Cause.BILL_DISCREPANCY, Confidence.OBSERVED,
                "${line.finding.charge?.name ?: line.finding.check?.name ?: "Charge"} does not match: " +
                    "observed ${line.finding.observed ?: "?"}, expected ${line.finding.expected ?: "?"}.",
                "This assumes the tariff schedule is correctly applied.",
                NextAction.REVIEW_CHARGES, ids))
        }
    }
    for (line in billCheck.ask) {
        if (line is Line.Engine) {
            extraFindings.add(InvestigationFinding(
                Cause.ADDITIONAL_CHARGES, Confidence.POSSIBLE,
                "${line.finding.charge?.name ?: "Item"} needs checking.",
                "A written query to the electricity company may resolve this.",
                NextAction.CHECK_TARIFF, ids))
        }
    }

    val mergedFindings = findings + extraFindings
    return copy(
        billCheck = billCheck,
        findings = mergedFindings,
        nextAction = mergedFindings.firstOrNull()?.action ?: nextAction
    )
}

/** Builds [UsageChange] from the user's answers for the investigation engine. */
fun usageChanges(applianceName: String, moreHours: Boolean): List<UsageChange> = buildList {
    if (applianceName.isNotBlank()) {
        add(UsageChange(applianceName.trim(), BigDecimal(1000), BigDecimal.ZERO, BigDecimal(2), 30))
    }
    if (moreHours) {
        add(UsageChange("General use", BigDecimal(500), BigDecimal(4), BigDecimal(6), 30))
    }
}
