package bijlicheck.vision.bill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class MeterVsBillTest {

    private fun bill(
        closing: String = "1000", units: String = "300",
        from: String = "10-11-2026", to: String = "10-12-2026", meter: String? = "MP123",
        opening: String = "700"
    ) = BillEntry(
        mapOf(
            BillField.METER to meter.orEmpty(),
            BillField.FROM to from, BillField.TO to to,
            BillField.OPENING to opening, BillField.CLOSING to closing,
            BillField.UNITS to units, BillField.PAYABLE to "1500"
        ),
        Utility.MSEDCL, Supply.HOME, false, false, true, true
    )

    private fun own(kwh: String, day: String, serial: String = "MP123") =
        OwnReading(serial, LocalDate.parse(day), BigDecimal(kwh))

    @Test
    fun todayReadingBelowBilledPresentIsWrong() {
        val result = MeterVsBill.check(bill(), listOf(own("950", "2026-12-15")), LocalDate.parse("2026-12-16"))
        assertEquals(MeterVerdict.WRONG, result.verdict)
    }

    @Test
    fun billedDailyWayAboveRealUseIsAskNeverWrong() {
        // Bill: 300 units over 30 days = 10/day. Meter since the bill: 1000 -> 1050 over 10 days = 5/day.
        val r = MeterVsBill.check(bill(), listOf(own("1050", "2026-12-20")), LocalDate.parse("2026-12-21"))
        assertEquals(MeterVerdict.ASK, r.verdict) // 10 > 1.5 * 5
        assertEquals(0, BigDecimal("10.00").compareTo(r.billedDaily))
        assertEquals(0, BigDecimal("5.00").compareTo(r.actualDaily))
    }

    @Test
    fun closeDailyUseAgrees() {
        // 10 days at 8 units/day actual vs 10 billed: ratio 1.25, not enough to ask.
        val r = MeterVsBill.check(bill(), listOf(own("1080", "2026-12-20")), LocalDate.parse("2026-12-21"))
        assertEquals(MeterVerdict.AGREE, r.verdict)
    }

    @Test
    fun photoOnReadingDayMustMatchExactly() {
        val match = MeterVsBill.check(bill(), listOf(own("1000", "2026-12-10")), LocalDate.parse("2026-12-11"))
        assertEquals(MeterVerdict.AGREE, match.verdict)
        assertTrue(match.exact)
        val mismatch = MeterVsBill.check(bill(), listOf(own("0999", "2026-12-11")), LocalDate.parse("2026-12-12"))
        assertEquals(MeterVerdict.WRONG, mismatch.verdict)
        // The exact check also forgives one day early: the utility may read a day before the bill date.
        val early = MeterVsBill.check(bill(), listOf(own("1000", "2026-12-09")), LocalDate.parse("2026-12-10"))
        assertEquals(MeterVerdict.AGREE, early.verdict)
    }

    @Test
    fun readingFromAnotherMeterDoesNotCount() {
        val r = MeterVsBill.check(bill(), listOf(own("950", "2026-12-15", serial = "OTHER")), LocalDate.parse("2026-12-16"))
        assertEquals(MeterVerdict.NONE, r.verdict)
    }

    @Test
    fun oldReadingBeforeTheBillingPeriodIsIgnored() {
        val r = MeterVsBill.check(bill(), listOf(own("950", "2026-11-05")), LocalDate.parse("2026-12-16"))
        assertEquals(MeterVerdict.NONE, r.verdict)
    }

    @Test
    fun noReadingGivesNone() {
        val r = MeterVsBill.check(bill(), emptyList(), LocalDate.parse("2026-12-16"))
        assertEquals(MeterVerdict.NONE, r.verdict)
    }

    @Test
    fun withoutMeterNumberAnyHouseholdReadingCounts() {
        val r = MeterVsBill.check(bill(meter = null), listOf(own("950", "2026-12-15", serial = "MP9")), LocalDate.parse("2026-12-16"))
        assertEquals(MeterVerdict.WRONG, r.verdict)
    }

    @Test
    fun futureReadingIsNotUsed() {
        val r = MeterVsBill.check(bill(), listOf(own("950", "2026-12-25")), LocalDate.parse("2026-12-16"))
        assertEquals(MeterVerdict.NONE, r.verdict)
    }

    @Test
    fun midCycleReadingIsNotWrong() {
        // A reading inside the billed period below the billed present reading is not proof of anything yet.
        val r = MeterVsBill.check(bill(), listOf(own("900", "2026-11-28")), LocalDate.parse("2026-12-01"))
        assertEquals(MeterVerdict.AGREE, r.verdict)
    }

    @Test
    fun readingBeforeBillEndIsAllowed() {
        // The exact-match window applies around the bill end; a reading far before it but >= FROM simply agrees.
        val r = MeterVsBill.check(bill(), listOf(own("1001", "2026-12-01")), LocalDate.parse("2026-12-02"))
        assertFalse(r.verdict == MeterVerdict.WRONG)
    }
}
