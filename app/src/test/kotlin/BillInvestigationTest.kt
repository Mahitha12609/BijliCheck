package bijlicheck.vision.records

import bijlicheck.vision.bill.BillEntry
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.Supply
import bijlicheck.vision.bill.Utility
import bijlicheck.vision.truth.Off
import bijlicheck.vision.truth.Verdict
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class BillInvestigationTest {
    private fun bill(id: String, from: String, to: String, units: Int) = SavedBill(id, BillEntry(
        mapOf(BillField.FROM to from, BillField.TO to to, BillField.UNITS to units.toString(),
            BillField.METER to "AB-12", BillField.PAYABLE to "2000", BillField.LOAD to "2",
            BillField.MULTIPLIER to "1"),
        Utility.MSEDCL, Supply.HOME, false, false, true, false
    ))

    private val prior = bill("previous", "01-09-2026", "01-10-2026", 240)
    private val current = bill("current", "01-10-2026", "01-11-2026", 248)
    private val base = InvestigationInput(current, listOf(prior))
    private val test = SavedTest("test", Instant.parse("2026-10-15T08:00:00Z"), "ab12", 3200,
        "off.mp4", Off.QUIET, true, 0, 60, "load.mp4", null, Verdict.HIGH, "1000", 1500, 1200)

    private fun SavedBill.with(vararg fields: Pair<BillField, String>) =
        copy(entry = entry.copy(text = entry.text + fields))

    private fun InvestigationResult.has(cause: Cause) = findings.any { it.cause == cause }

    private fun result(input: InvestigationInput): InvestigationResult = investigate(input).also {
        assertEquals(it.findings.first().action, it.nextAction)
        assertTrue(it.findings.all { f -> f.evidence.isNotBlank() && f.limitation.isNotBlank() && f.sourceIds.isNotEmpty() })
    }

    @Test fun noHigherPaceOnEqualPeriods() {
        val equal = bill("now", "01-10-2026", "31-10-2026", 240)
        val answer = result(base.copy(current = equal))
        assertTrue(answer.has(Cause.STABLE))
        assertFalse(answer.has(Cause.CONSUMPTION))
        assertFalse(answer.has(Cause.LONGER_PERIOD))
    }

    @Test fun unchangedDailyUseWithMatchingPhotosNeedsNoFaultClaim() {
        val now = current.with(BillField.OPENING to "500", BillField.CLOSING to "748")
        val photos = listOf("10-01" to 500, "11-01" to 748).map { (day, value) ->
            MeterReading(day, "AB12", Instant.parse("2026-${day}T05:00:00Z"), value.toBigDecimal())
        }
        val answer = result(base.copy(current = now, readings = photos, tests = listOf(test.copy(verdict = Verdict.NORMAL))))
        assertFalse(answer.has(Cause.METER_SCREENING))
        assertFalse(answer.has(Cause.BILL_DISCREPANCY))
        assertFalse(answer.has(Cause.CONSUMPTION))
        assertTrue(answer.billCheck!!.wrong.isEmpty())
    }

    @Test fun ambiguousBoundaryCannotBecomeConfirmedEvidence() {
        val first = MeterReading("a", "AB12", Instant.parse("2026-10-01T05:00:00Z"), 500.toBigDecimal())
        val second = first.copy(id = "b", at = first.at.plusSeconds(3600), kwh = 600.toBigDecimal())
        val answer = result(base.copy(current = current.with(BillField.OPENING to "500"), readings = listOf(first, second)))
        assertTrue(answer.findings.any { it.evidence.contains("Different readings") })
        assertFalse(answer.has(Cause.BILL_DISCREPANCY))
    }

    @Test fun moreUnitsOnlyBecauseOfDays() {
        val answer = result(base)
        assertTrue(answer.has(Cause.LONGER_PERIOD))
        assertFalse(answer.has(Cause.CONSUMPTION))
        assertEquals(0, answer.extraDaysKWh!!.compareTo(8.toBigDecimal()))
        assertEquals(0, answer.paceChangeKWh!!.signum())
    }

    @Test fun longerAndFasterWithHouseholdChange() {
        val longer = bill("now", "01-10-2026", "06-11-2026", 324)
        val heater = UsageChange("Heater", 1000.toBigDecimal(), 1.toBigDecimal(), 2.toBigDecimal(), 36)
        val answer = result(base.copy(current = longer, changes = listOf(heater)))
        assertTrue(answer.has(Cause.CONSUMPTION) && answer.has(Cause.LONGER_PERIOD))
        assertEquals(0, answer.extraDaysKWh!!.compareTo(48.toBigDecimal()))
        assertEquals(0, answer.paceChangeKWh!!.compareTo(36.toBigDecimal()))
        val possible = answer.findings.single { it.cause == Cause.HOUSEHOLD_CHANGE }
        assertTrue(possible.evidence.contains("36 kWh"))
        assertEquals(Confidence.POSSIBLE, possible.confidence)
        assertFalse(result(base.copy(changes = listOf(heater))).has(Cause.HOUSEHOLD_CHANGE))
    }

    @Test fun multipleFinancialCauses() {
        val now = current.with(BillField.ARREARS to "123", BillField.FUEL to "75", BillField.ENERGY to "1994.40")
        val before = prior.with(BillField.FUEL to "50", BillField.ENERGY to "1200")
        val answer = result(base.copy(current = now, previous = listOf(before)))
        assertTrue(answer.has(Cause.ARREARS) && answer.has(Cause.ADDITIONAL_CHARGES))
        assertEquals(NextAction.CHECK_RECEIPT, answer.nextAction)
        assertEquals(Confidence.POSSIBLE, answer.findings.first { it.cause == Cause.TARIFF_CHANGE }.confidence)
    }

    @Test fun tariffMismatchBecomesAQuestionBeforeReceiptReview() {
        val answer = result(base.copy(current = current.with(BillField.ENERGY to "1550", BillField.ARREARS to "123")))
        assertEquals(NextAction.CHECK_TARIFF, answer.nextAction)
        assertEquals(Confidence.POSSIBLE, answer.findings.first().confidence)
        assertTrue(answer.has(Cause.ARREARS))
    }

    @Test fun provisionalTariffsCannotProveErrors() {
        for (utility in listOf(Utility.PVVNL, Utility.APEPDCL)) {
            val entry = current.entry.copy(utility = utility, text = current.entry.text + (BillField.ENERGY to "1"))
            val answer = result(InvestigationInput(current.copy(entry = entry)))
            assertTrue(answer.billCheck!!.wrong.isEmpty())
            assertFalse(answer.has(Cause.BILL_DISCREPANCY))
            assertTrue(answer.findings.any { it.action == NextAction.CHECK_TARIFF })
        }
    }

    @Test fun readingContradictionTakesPriority() {
        val now = current.with(BillField.OPENING to "1000", BillField.CLOSING to "1248", BillField.ARREARS to "300")
        val photo = MeterReading("photo", "AB12", test.at, 950.toBigDecimal())
        val input = base.copy(current = now, readings = listOf(photo))
        val answer = result(input)
        assertEquals(NextAction.VERIFY_READING, answer.nextAction)
        assertTrue("photo" in answer.findings.first().sourceIds)
        for (ignored in listOf(photo.copy(leftOut = true), photo.copy(serial = null), photo.copy(serial = "OTHER"))) {
            assertFalse(result(input.copy(readings = listOf(ignored))).has(Cause.BILL_DISCREPANCY))
        }
    }

    @Test fun laterPhotoCanContradictClosingReading() {
        val photo = MeterReading("later", "AB12", Instant.parse("2026-11-05T08:00:00Z"), 900.toBigDecimal())
        val answer = result(base.copy(current = current.with(BillField.CLOSING to "1000"), readings = listOf(photo)))
        assertEquals(NextAction.VERIFY_READING, answer.nextAction)
        assertTrue("later" in answer.findings.first().sourceIds)
    }

    @Test fun estimatedBillAndBoundaryMismatchAreNotProofOfFault() {
        val now = current.with(BillField.OPENING to "1200")
        val answer = result(base.copy(current = now.copy(entry = now.entry.copy(actualReading = false)),
            previous = listOf(prior.with(BillField.CLOSING to "1190"))))
        assertEquals(NextAction.VERIFY_READING, answer.nextAction)
        assertEquals(2, answer.findings.count { it.cause == Cause.BILL_DISCREPANCY && it.confidence == Confidence.POSSIBLE })
    }

    @Test fun historicalReadingsCanDisagreeWithBillTrend() {
        val photos = listOf("09-01" to 100, "10-01" to 340, "11-01" to 650).map { (day, value) ->
            MeterReading(day, "AB12", Instant.parse("2026-${day}T00:00:00Z"), value.toBigDecimal())
        }
        val answer = result(base.copy(readings = photos))
        assertTrue(answer.findings.any { it.cause == Cause.BILL_DISCREPANCY && it.sourceIds.containsAll(photos.map { p -> p.id }) })
    }

    @Test fun nearestEarlierMatchingRecordOnly() {
        val old = bill("older", "01-08-2026", "01-09-2026", 300)
        val wrong = prior.copy(id = "other").with(BillField.METER to "X")
        val overlap = bill("overlap", "15-09-2026", "15-10-2026", 250)
        val utility = prior.copy(id = "utility", entry = prior.entry.copy(utility = Utility.KESCO))
        assertEquals(prior.id, result(base.copy(previous = listOf(old, wrong, overlap, utility, prior, current))).previous?.id)
        assertNull(result(base.copy(previous = listOf(wrong, overlap, utility))).previous)
        assertNull(result(base.copy(previous = listOf(prior, prior.copy(id = "duplicate")))).previous)
    }

    @Test fun noHistoryOrMissingIdentityDoesNotInventComparison() {
        val answer = result(InvestigationInput(current))
        assertNull(answer.previous)
        assertNull(answer.paceChangeKWh)
        assertTrue(answer.has(Cause.INSUFFICIENT_EVIDENCE))
        for (identity in listOf("", "unknown", "---")) {
            val unlinked = result(base.copy(current = current.with(BillField.METER to identity), tests = listOf(test)))
            assertNull(unlinked.previous)
            assertFalse(unlinked.has(Cause.METER_SCREENING))
            assertEquals(NextAction.CONFIRM_METER, unlinked.nextAction)
        }
        val invalid = result(base.copy(current = current.with(BillField.TO to "01-10-2026")))
        assertNull(invalid.current)
        assertNull(invalid.billCheck)
    }

    @Test fun onlyRelevantReliableScreeningCanSuggestRetest() {
        val positive = result(base.copy(tests = listOf(test)))
        assertEquals(Confidence.POSSIBLE, positive.findings.single { it.cause == Cause.METER_SCREENING }.confidence)
        for (ignored in listOf(test.copy(serial = "B"), test.copy(serial = null), test.copy(off = Off.SHAKY),
            test.copy(off = Off.UNREADABLE), test.copy(verdict = Verdict.NORMAL),
            test.copy(at = Instant.parse("2026-11-15T08:00:00Z")))) {
            assertFalse(result(base.copy(tests = listOf(ignored))).has(Cause.METER_SCREENING))
        }
    }
}
