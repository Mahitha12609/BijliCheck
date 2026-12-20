package bijlicheck.vision.bill

import bijlicheck.billing.xray.Check
import bijlicheck.vision.bill.BillField.*
import bijlicheck.vision.records.*
import bijlicheck.vision.text.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TelanganaBillTest {
    // Anonymized transcription. Unrelated identity, address and contact rows are deliberately absent.
    private val receipt = listOf(
        "TGSPDCL", "LT-ELECTRICITY", "BILL-CUM NOTICE", "Cat:1A DOMESTIC",
        "Contracted Load 1.00 KW", "Meter No.00098765(IR)", "MF: 1.00 Ph:1", "PF: 1.0",
        "Date Sts Rdg(KWH)", "Present 06/12/26 01 5201", "Previous 06/11/26 01 5161",
        "Units: 40 Days: 30", "Recorded MD 0.86 KW",
        "Energy Charges 78.00", "Fixed Charges 10.00", "Customer Charges 40.00",
        "Electricity Duty 2.40", "Interest on ED 0.00", "Surcharge 0.00", "PP TRUEUP Charges 30.00",
        "FY-2022-23 Units 60 @50P", "FSA/FCA Charges 0.00", "Subsidy 0.00",
        "Adjustment 0.00", "Interest on CD 0.00", "Loss/Gain -0.40", "Bill Amount 160.00",
        "Arrears", "Arrears as on 31-03-26 0.00", "Arrears after 01-04-26 0.00",
        "ACD Due 0.00", "Total Due 160.00", "Due Date 20-12-2026"
    )

    private fun parse(lines: List<String> = receipt): BillPage {
        val words = lines.flatMapIndexed { index, line ->
            Regex("""\S+""").findAll(line).map {
                val top = 400 + 32 * index
                Word(it.value, Box(it.range.first * 9, top, (it.range.last + 1) * 9, top + 18))
            }.toList()
        }
        return readBillPage(PageText(lines.joinToString("\n"), words.reversed()))
    }

    @Test fun readsReceiptAndChecksArithmeticWithoutBorrowingAnyTariff() {
        val page = parse()
        assertEquals(Utility.TGSPDCL, page.utility)
        val expected = mapOf(CATEGORY to "1A Domestic", LOAD to "1.00", METER to "00098765",
            FROM to "06-11-2026", TO to "06-12-2026", OPENING to "5161", CLOSING to "5201",
            MULTIPLIER to "1.00", UNITS to "40", ENERGY to "78.00", FIXED to "10.00",
            CUSTOMER to "40.00", TAXES to "2.40", PP_TRUE_UP to "30.00", ROUNDING to "-0.40",
            PAYABLE to "160.00")
        expected.forEach { (field, value) -> assertEquals(field.name, value, page.values[field]) }
        val entry = BillEntry(page.values, page.utility, Supply.HOME, actualReading = true, everyCharge = true)
        assertTrue(entry.ready)
        assertNull(entry.upAccount())
        assertNull(entry.monthlyCharges(LocalDate.of(2026, 11, 6), 40.toBigDecimal()))
        val result = checkBill(entry, "test", listOf(OwnReading("00098765", LocalDate.of(2026,12,6), 5201.toBigDecimal())))
        assertTrue(result.wrong.isEmpty())
        assertTrue(result.right.filterIsInstance<Line.Own>().any { it.note == Note.OWN_READING })
        val matched = result.right.filterIsInstance<Line.Engine>().map { it.finding.check }
        assertTrue(Check.BILL_SUM in matched && Check.BILLED_UNITS in matched)
        // Tariff is now applied — charge checks appear in right (all match for this bill)
        assertTrue(Check.CHARGE in matched)
        val altered = entry.copy(text = entry.text + (UNITS to "42") + (PAYABLE to "162"))
        val wrong = checkBill(altered, "test", emptyList()).wrong.filterIsInstance<Line.Engine>().map { it.finding.check }
        assertTrue(Check.BILL_SUM in wrong && Check.BILLED_UNITS in wrong)
        val investigation = investigate(InvestigationInput(SavedBill("receipt", entry)))
        assertTrue(investigation.findings.any { it.cause == Cause.ADDITIONAL_CHARGES })
    }

    @Test fun variesCompanyAmountsStatusAndMeterSuffix() {
        for (alias in listOf("TSSPDCL", "TG SPDCL", "Southern Power Distribution Company of Telangana Limited")) {
            val output = parse(listOf(alias, "Cat: 1-B Domestic", "Meter No.00123456 (IR)", "MF:2.0 Ph:1",
                "Present 3-Jan-27 02 195", "Previous 3-Dec-26 01 144", "Units:102 Days:31",
                "PP True-up Charges 15.60", "Adjustment -1.50", "Loss / Gain − 0.25", "Bill Amount 220.00", "Total Due 221.00"))
            assertEquals(Utility.TGSPDCL, output.utility)
            assertEquals("00123456", output.values[METER])
            assertEquals("03-01-2027", output.values[TO])
            assertEquals("195", output.values[CLOSING])
            assertEquals("2.0", output.values[MULTIPLIER])
            assertEquals("102", output.values[UNITS])
            assertEquals("15.60", output.values[PP_TRUE_UP])
            assertEquals("-1.50", output.values[OTHER])
            assertEquals("-0.25", output.values[ROUNDING])
            assertEquals("221.00", output.values[PAYABLE])
        }
    }

    @Test fun ambiguousOrAbsentReadingsAreNeverStatusNumbers() {
        val p = parse(listOf("TGSPDCL", "Date Sts Rdg(KWH)", "Present 06/12/26 01",
            "Previous 06/11/26 01 45 46", "Total Due 50.00", "Total Due 51.00"))
        assertNull(p.values[CLOSING])
        assertNull(p.values[OPENING])
        assertNull(p.values[PAYABLE])
        assertTrue(p.uncertain.containsAll(listOf(OPENING, CLOSING, PAYABLE)))
    }

    @Test fun stripsRetainBothEndsAndOwnOverlapOnce() {
        for ((width, height) in listOf(278 to 1280, 960 to 1280, 1100 to 24000, 3200 to 18000)) {
            val plan = BillBands(width, height)
            assertEquals(0, plan.strips.first().top)
            assertEquals(height, plan.strips.last().bottom)
            for ((left, right) in plan.strips.zipWithNext()) {
                assertTrue(left.bottom > right.top)
                assertEquals(left.end, right.start)
                for (row in listOf(left.end - 10, left.end, left.end + 10)) {
                    val words = listOf(left, right).mapNotNull { strip ->
                        val y = (row - strip.top) * plan.enlargement / plan.sample
                        strip.place(Word("test", Box(0, y - 2, 30, y + 2)), plan.sample, plan.enlargement)
                    }
                    assertEquals(1, words.size)
                    assertEquals(row, words.single().box.middle)
                }
            }
        }
    }

    @Test fun additionalAmountsAreSignedAndOldDuesAreSummedOnlyOnce() {
        val pg = parse(receipt.map {
            when (it) {
                "Adjustment 0.00" -> "Adjustment (2.50)"
                "Arrears as on 31-03-26 0.00" -> "Arrears as on 31-03-26 15.00"
                "Arrears after 01-04-26 0.00" -> "Arrears after 01-04-26 5.00"
                "Total Due 160.00" -> "Total Due 177.50"
                else -> it
            }
        })
        assertEquals("-2.50", pg.values[OTHER])
        assertEquals("20.00", pg.values[ARREARS])
        assertEquals("177.50", pg.values[PAYABLE])
        val entry = BillEntry(pg.values - LOAD, pg.utility, Supply.HOME, actualReading = true, everyCharge = true)
        assertTrue(entry.ready)
        val report = checkBill(entry, "receipt", emptyList())
        assertTrue(report.right.filterIsInstance<Line.Engine>().any { it.finding.check == Check.BILL_SUM })
        assertTrue(report.wrong.isEmpty())
    }

    @Test fun chargeAmbiguityRemainsVisibleAndTariffNeverPricesAnEstimate() {
        val pg = parse(receipt + "PP TRUEUP Charges 999.00")
        assertTrue(PP_TRUE_UP in pg.uncertain)
        assertNull(pg.values[PP_TRUE_UP])
        val entry = BillEntry(pg.values, pg.utility, Supply.HOME, actualReading = false, everyCharge = false)
        val report = checkBill(entry, "receipt", emptyList())
        // Tariff is not applied for estimated bills (xray stops at BASIS). Wrong stays empty.
        assertTrue(report.wrong.isEmpty())
        assertTrue(report.ask.any { it is Line.Own && (it as Line.Own).note == Note.ESTIMATED })
    }

    @Test fun repeatedArrearsMustNotBeCountedTwice() {
        val output = parse(receipt + "Arrears 50.00")
        assertTrue(ARREARS in output.uncertain)
        assertNull(output.values[ARREARS])
    }

    @Test fun clippedHeadingRequiresSupportingLayout() {
        assertNull(parse(listOf("IGSPDCL")).utility)
        assertEquals(Utility.TGSPDCL, parse(listOf("IGSPDCL") + receipt.drop(1)).utility)
        assertNull(parse(receipt + "MSEDCL").utility)
    }

    // A correct thermal bill misread by the scanner: fixed 10→13, customer 40→43, a phantom 16.80 on the
    // Interest-on-CD line, rounding -0.40→-8.40 and the previous reading row missed entirely.
    @Test fun ocrMisreadsAskForTwoChecksThenTheConfirmedBillPasses() {
        val pg = parse(listOf(
            "TGSPDCL", "LT-ELECTRICITY", "BILL-CUM NOTICE", "Cat:1A DOMESTIC",
            "Contracted Load 1.03 KW", "Meter No.00098765(IR)", "MF: 1.00 Ph:1", "PF: 1.0",
            "Date Sts Rdg(KWH)", "Present 06/12/26 01 5201",
            "Units: 40 Days: 30", "Recorded MD 0.86 KW",
            "Energy Charges 78.00", "Fixed Charges 13.00", "Customer Charges 43.00",
            "Electricity Duty 2.40", "PP TRUEUP Charges 30.00",
            "FY-2022-23 Units 60 @50P", "Subsidy 0.00", "Adjustment 0.00",
            "Interest on CD 16.80", "Loss/Gain -8.40", "Bill Amount 160.00",
            "Arrears", "Arrears as on 31-03-26 0.00", "Arrears after 01-04-26 0.00",
            "ACD Due 0.00", "Total Due 160.00", "Due Date 20-12-2026"
        ))
        assertEquals(Utility.TGSPDCL, pg.utility)
        // The missing previous row is derived from present minus units and marked as derived.
        assertEquals("5161", pg.values[OPENING])
        assertTrue(OPENING in pg.derived)
        // Interest-on-CD is not arrears, and the oversized rounding is not a usable line.
        assertEquals("0.00", pg.values[ARREARS])
        assertEquals("0.00", pg.values[OTHER])
        assertFalse(pg.suggestions.any { it.field == ARREARS })
        // Exactly the two digit swaps that make the lines add up to the printed total.
        assertEquals(2, pg.suggestions.size)
        val fixes = pg.suggestions.associate { it.field to it.correct }
        assertEquals("10.00", fixes[FIXED])
        assertEquals("40.00", fixes[CUSTOMER])
        // With the true values confirmed (load included), the verdict is a pass, not a mismatch.
        val entry = BillEntry(pg.values + fixes + (LOAD to "1.00") + (FROM to "06-11-2026"), pg.utility, Supply.HOME,
            actualReading = true, everyCharge = true)
        assertTrue(entry.ready)
        val result = checkBill(entry, "misread", emptyList())
        assertTrue("wrong: $result", result.wrong.isEmpty())
        assertTrue(result.right.filterIsInstance<Line.Engine>().any { it.finding.check == Check.BILL_SUM })
        assertTrue(result.right.filterIsInstance<Line.Engine>().any { it.finding.check == Check.CHARGE })
        assertTrue(result.ask.isEmpty())
    }
}
