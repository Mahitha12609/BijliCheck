package bijlicheck.vision.bill

import bijlicheck.billing.tariff.Charge
import bijlicheck.billing.tariff.Issue
import bijlicheck.billing.xray.Check
import bijlicheck.vision.text.Box
import bijlicheck.vision.text.PageText
import bijlicheck.vision.text.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Bills are written for these tests in common layouts. They are not copied from real bills. */
class BillTest {
    /** Each string is a printed line. Words keep their position on the line. */
    private fun page(vararg lines: String, tilt: Double = 0.0): PageText {
        val words = lines.flatMapIndexed { row, line ->
            Regex("""\S+""").findAll(line).map {
                val left = it.range.first * 10
                val top = 100 + row * 40 + (left * tilt).toInt()
                Word(it.value, Box(left, top, (it.range.last + 1) * 10, top + 20))
            }.toList()
        }
        return PageText(lines.joinToString("\n"), words.shuffled(java.util.Random(3)))
    }

    private val printed = arrayOf(
        "MAHAVITARAN  Maharashtra State Electricity Distribution Co. Ltd.",
        "Consumer No: 170012345678        Bill Date: 03-10-2026",
        "Meter No: 07612345678            Due Date: 20-10-2026",
        "Sanctioned Load: 2 kW            Reading Status: Normal",
        "Previous Reading Date: 01-09-2026     Current Reading Date: 01-OCT-26",
        "Current Reading    Previous Reading    MF      Units Consumed",
        "    1150               1000            1.00       150",
        "Fixed Charges                                130.00",
        "Energy Charges        150   units            936.00",
        "Wheeling Charges      150 @ 1.60             240.00",
        "Electricity Duty 16%                         208.96",
        "Arrears                                        0.00",
        "Amount Payable                        Rs. 1,510.00",
        "Amount payable after 20-10-2026           1,530.00"
    )
    private val read = mapOf(
        BillField.METER to "07612345678", BillField.LOAD to "2", BillField.FROM to "01-09-2026", BillField.TO to "01-10-2026",
        BillField.DUE to "20-10-2026",
        BillField.CLOSING to "1150", BillField.OPENING to "1000", BillField.MULTIPLIER to "1.00", BillField.UNITS to "150",
        BillField.FIXED to "130.00", BillField.ENERGY to "936.00", BillField.WHEELING to "240.00",
        BillField.TAXES to "208.96", BillField.ARREARS to "0.00", BillField.PAYABLE to "1510.00"
    )

    @Test
    fun readsLinesAndTables() {
        assertEquals(BillPage(read, Utility.MSEDCL, true), readBillPage(page(*printed)))
    }

    @Test
    fun readsASlightlyTiltedPage() {
        assertEquals(read, readBillPage(page(*printed, tilt = 0.02)).values)
    }

    @Test
    fun neverReadsTheConsumerNumber() {
        assertFalse(readBillPage(page(*printed)).values.values.any { "170012345678" in it })
    }

    @Test
    fun leavesUnclearValuesOut() {
        fun values(vararg lines: String) = readBillPage(page(*lines)).values
        assertTrue(values("Fixed Charges 130.00", "Fixed Charges 260.00").isEmpty())
        assertTrue(values("Energy Charges 150.00 936.00").isEmpty())
        assertTrue(values("Current Reading 1150 1160").isEmpty())
        assertTrue(values("Units Consumed I50").isEmpty())
        assertTrue(values("Amount Payable after due date 1530").isEmpty())
        assertTrue(values("Energy Charges -50.00", "Previous Reading Date 31-02-2026").isEmpty())
        assertEquals(BillPage(), readBillPage(page()))
    }

    @Test
    fun recognisesEstimatedBillsAndUtilities() {
        assertEquals(false, readBillPage(page("Meter Status: RNT")).actualReading)
        assertEquals(false, readBillPage(page("Average billing", "Reading Status Normal")).actualReading)
        assertNull(readBillPage(page("Average daily use 5 units")).actualReading)
        assertEquals(Utility.PVVNL, readBillPage(page("Paschimanchal Vidyut Vitran Nigam")).utility)
        assertNull(readBillPage(page("PVVNL MVVNL")).utility)
    }

    private val entry = BillEntry(
        read, Utility.MSEDCL, Supply.HOME, threePhase = false, corporationArea = false,
        actualReading = true, everyCharge = true
    )

    private fun BillEntry.with(vararg changes: Pair<BillField, String>) = copy(text = text + changes)
    private fun check(entry: BillEntry, vararg own: OwnReading) = checkBill(entry, "bill-1", own.toList())
    private fun List<Line>.checks(): List<Any> = filterIsInstance<Line.Engine>().map { it.finding.charge ?: it.finding.check }
    private fun List<Line>.notes() = filterIsInstance<Line.Own>().map { it.note }
    private fun own(date: String, kwh: String, serial: String = "07612345678") =
        OwnReading(serial, LocalDate.parse(date), kwh.toBigDecimal())

    @Test
    fun aCorrectBillHasNothingWrong() {
        val result = check(entry)
        assertEquals(emptyList<Line>(), result.wrong + result.ask)
        assertTrue(result.right.checks().containsAll(listOf(Charge.FIXED, Charge.ENERGY, Charge.WHEELING, Check.BILLED_UNITS)))
        assertFalse(Check.LICENSEE in result.right.checks() || Check.CATEGORY in result.right.checks())
        // The bill is the only source for its own tax, so it must not be called correct.
        assertTrue(Charge.TAXES in result.unchecked.checks())
        assertEquals(listOf(Note.NO_OWN_READING), result.unchecked.notes())
    }

    @Test
    fun findsPlantedErrors() {
        assertEquals(listOf<Any>(Charge.ENERGY), check(entry.with(BillField.ENERGY to "986", BillField.PAYABLE to "1560")).wrong.checks())
        assertTrue(Check.BILLED_UNITS in check(entry.with(BillField.UNITS to "180")).wrong.checks())
        assertEquals(listOf<Any>(Check.BILL_SUM), check(entry.with(BillField.PAYABLE to "1700")).wrong.checks())
        assertTrue(Check.CATEGORY in check(entry.copy(supply = Supply.SHOP)).wrong.checks())
        assertTrue(Check.READING_GAP in check(entry.with(BillField.CLOSING to "900")).unchecked.checks())
    }

    @Test
    fun ordinaryRoundingIsNotAnError() {
        assertFalse(Check.BILL_SUM in check(entry).wrong.checks())
        assertEquals(emptyList<Any>(), check(entry.with(BillField.PAYABLE to "1515")).wrong.checks())
    }

    @Test
    fun missingChargesAreNotCalledErrors() {
        val partial = entry.copy(text = entry.text - BillField.WHEELING - BillField.TAXES, everyCharge = false)
        assertEquals(emptyList<Line>(), check(partial).wrong)
    }

    @Test
    fun fixedChargeIncludesTheCityAndLoadParts() {
        val city = entry.copy(corporationArea = true)
        assertTrue(Charge.FIXED in check(city.with(BillField.FIXED to "140", BillField.PAYABLE to "1520")).right.checks())
        assertEquals(listOf<Any>(Charge.FIXED), check(city.with(BillField.FIXED to "150", BillField.PAYABLE to "1530")).wrong.checks())
        val large = entry.copy(threePhase = true).with(BillField.LOAD to "12", BillField.FIXED to "650", BillField.PAYABLE to "2030")
        assertTrue(Charge.FIXED in check(large).right.checks())
    }

    @Test
    fun raisesQuestionsWithoutCallingThemErrors() {
        assertEquals(listOf(Note.ESTIMATED), check(entry.copy(actualReading = false)).ask.notes())
        assertEquals(listOf(Note.OLD_DUES), check(entry.with(BillField.ARREARS to "500", BillField.PAYABLE to "2010")).ask.notes())
        assertEquals(listOf(Note.LONG_PERIOD), check(entry.with(BillField.TO to "07-10-2026")).ask.notes())
        val short = check(entry.with(BillField.TO to "28-09-2026")).unchecked.filterIsInstance<Line.Engine>()
        assertTrue(short.any { it.finding.issue == Issue.NON_MONTHLY_CYCLE })
    }

    @Test
    fun comparesWithTheUsersOwnPhotos() {
        assertEquals(listOf(Note.OWN_READING), check(entry, own("2026-10-01", "1152.4")).right.notes())
        assertEquals(listOf(Note.OWN_READING), check(entry, own("2026-10-01", "1120")).ask.notes())
        // The bill claims 1150 on 1 October, but the meter still showed less four days later.
        assertEquals(listOf(Note.OWN_READING_CONFLICT), check(entry, own("2026-10-05", "1100")).wrong.notes())
        assertEquals(listOf(Note.OWN_READING_CONFLICT), check(entry, own("2026-08-20", "1010")).wrong.notes())
        for (other in listOf(own("2026-10-05", "1100", "999999"), own("2026-10-05", "1180")))
            assertEquals(listOf(Note.NO_OWN_READING), check(entry, other).unchecked.notes())
    }

    @Test
    fun upBillsStayProvisional() {
        val up = entry.copy(utility = Utility.PVVNL, supply = Supply.VILLAGE, text = entry.text - BillField.WHEELING)
            .with(BillField.ENERGY to "600", BillField.FIXED to "180", BillField.PAYABLE to "989")
        val result = check(up)
        assertEquals(emptyList<Line>(), result.wrong)
        assertEquals(listOf<Any>(Charge.ENERGY), result.ask.checks())
        assertTrue(Charge.FIXED in result.unchecked.checks())
    }

    /** Laid out like the narrow printed bills of Andhra Pradesh, with the recogniser's usual slips. */
    private val narrow = arrayOf(
        "BNO            600111222333",
        "SCNO           131101A109999",
        "CAT :1                 PH :1",
        "CONIRACIED LOAD        2. OKW",
        "MNO        b512345     MF:1.0",
        "READING       MONTH       STS",
        "PRES KHH 5210 08-09-2026  1",
        "PREV KWH 5000 08-(08-2026 1",
        "AVG UNITS                 190",
        "BILLED UNITS              210",
        "ENERGY CHRG          1047. 00",
        "FIXED CHRG             20. 00",
        "CUST CHRG              50. 00",
        "ED                     12. 60",
        "ED INT                  0,00",
        "FPPCA2 CHRG             60.00",
        "FPPCA3(FY:2023-24)      20.00",
        "FPPCA4(FY: 2024-25)   -10. 50",
        "BILL AMOUNT           1199.10",
        "COVT SUBSIDY           120.00",
        "LOSS/GAIN               -0.10",
        "BILL AFT SUB          1079.00",
        "ARREARS",
        "BEF 01/04/26             0.00",
        "-1, 25",
        "NT BILL                077.75",
        "DUE DATE           22-09-2026",
        "NEW MIR NO             6512345"
    )
    private val andhra = mapOf(
        BillField.METER to "6512345", BillField.LOAD to "2.0", BillField.MULTIPLIER to "1.0",
        BillField.CLOSING to "5210", BillField.OPENING to "5000", BillField.TO to "08-09-2026", BillField.FROM to "08-08-2026",
        BillField.DUE to "22-09-2026",
        BillField.UNITS to "210", BillField.ENERGY to "1047.00", BillField.FIXED to "20.00", BillField.CUSTOMER to "50.00",
        BillField.TAXES to "12.60", BillField.FUEL to "69.50", BillField.CREDITS to "120.00", BillField.ROUNDING to "-0.10",
        BillField.ARREARS to "-1.25", BillField.PAYABLE to "1077.75"
    )
    private val andhraEntry = BillEntry(andhra, Utility.APEPDCL, Supply.HOME, actualReading = true, everyCharge = true)

    @Test
    fun readsANarrowAndhraBill() {
        val lines = narrow.map { if (it.startsWith("MNO")) it.replace(" b512345", "i512345") else it }.toTypedArray()
        assertEquals(andhra, readBillPage(page(*lines)).values)
        assertNull(readBillPage(page(*lines)).actualReading)
        // Nothing explains this total, so it is left for the user.
        val odd = narrow.map { it.replace("077.75", "1977.75") }.toTypedArray()
        assertNull(readBillPage(page(*odd)).values[BillField.PAYABLE])
        // 1.0 without its point is not a multiplier of 10.
        assertNull(readBillPage(page(*narrow.map { it.replace("MF:1.0", "MF:10") }.toTypedArray())).values[BillField.MULTIPLIER])
        // A fuel line that cannot be read would make the sum wrong.
        assertNull(readBillPage(page(*narrow.map { it.replace("20.00", "2O.0O") }.toTypedArray())).values[BillField.FUEL])
    }

    @Test
    fun checksAnAndhraBill() {
        assertTrue(andhraEntry.ready)
        val result = check(andhraEntry)
        assertEquals(emptyList<Line>(), result.wrong + result.ask)
        assertTrue(result.right.checks().containsAll(listOf(Check.BILLED_UNITS, Check.BILL_SUM)))
        assertTrue(result.unchecked.checks().containsAll(
            listOf(Charge.ENERGY_LESS_SUBSIDY, Charge.FIXED, Charge.CUSTOMER)
        ))
        // The rates are not confirmed, so a difference is only a question.
        val high = check(andhraEntry.with(BillField.ENERGY to "1147.00", BillField.PAYABLE to "1177.75"))
        assertEquals(emptyList<Line>(), high.wrong)
        assertEquals(listOf<Any>(Charge.ENERGY_LESS_SUBSIDY), high.ask.checks())
        // Sums and readings need no rates.
        assertEquals(listOf<Any>(Check.BILL_SUM), check(andhraEntry.with(BillField.PAYABLE to "1277.75")).wrong.checks())
        assertTrue(Check.BILLED_UNITS in check(andhraEntry.with(BillField.UNITS to "240")).wrong.checks())
    }

    @Test
    fun formKnowsWhatIsMissingOrWrong() {
        assertTrue(entry.ready)
        assertFalse(entry.copy(supply = null).ready)
        assertFalse(entry.copy(corporationArea = null).ready)
        assertTrue(entry.copy(utility = Utility.KESCO, corporationArea = null, threePhase = null).ready)
        assertTrue(entry.with(BillField.UNITS to "").isMissing(BillField.UNITS))
        for (wrong in listOf(
            BillField.TO to "01-08-2026", BillField.FROM to "2026", BillField.UNITS to "-5",
            BillField.MULTIPLIER to "0", BillField.ENERGY to "9O0"
        )) {
            assertTrue(wrong.toString(), entry.with(wrong).isWrong(wrong.first))
            assertFalse(entry.with(wrong).ready)
        }
        assertFalse(entry.with(BillField.ROUNDING to "-0.40").isWrong(BillField.ROUNDING))
    }

    @Test
    fun recordShowsWhatTheUserChanged() {
        val changed = entry.with(BillField.ENERGY to "986")
        val record = billRecord(BillPage(read, Utility.MSEDCL), changed, check(changed))
        assertEquals("936.00", record.getProperty("read.energy"))
        assertEquals("986", record.getProperty("confirmed.energy"))
        assertEquals("HOME", record.getProperty("confirmed.supply"))
    }
}
