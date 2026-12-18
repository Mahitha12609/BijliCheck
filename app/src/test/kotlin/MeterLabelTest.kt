package bijlicheck.vision.meter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Label texts are written for these tests, not copied from real meters. */
class MeterLabelTest {
    private fun details(text: String) = readMeterLabel(text).details

    @Test
    fun readsACompleteLabel() {
        val text = """
            GENUS
            AC STATIC WATTHOUR SMART METER
            1 Phase 2 Wire 240V 50Hz 5-30A
            Cl 1.0 3200 imp/kWh IS 16444
            Sr. No. GS1234567
            Year 2025
        """.trimIndent()
        assertEquals(MeterLabel(Subject.METER, MeterDetails("GS1234567", 3200, 1, "Genus")), readMeterLabel(text))
    }

    @Test
    fun readsPulseRatesInTheirUsualForms() {
        for (text in listOf(
            "3200 imp/kWh", "3200imp/kWh", "3,200 Imp/KWH", "3200 lmp/kVVh", "32001mp/kWh",
            "3200 imp.lkWh", "3200 pulses per kWh", "imp/kWh: 3200", "1 kWh = 3200 imp"
        )) assertEquals(text, 3200, details(text).impPerKwh)
        assertEquals(800, details("800 imp/kWh").impPerKwh)
    }

    @Test
    fun doesNotTakeOtherNumbersAsThePulseRate() {
        for (text in listOf(
            "3200 imp/kVArh", "Year 2023\nimp/kWh", "imp/kWh 2023", "00123.4 kWh", "3200", "1600 imp/kWh 3200 imp/kWh"
        )) assertNull(text, details(text).impPerKwh)
        assertEquals(3200, details("3200 imp/kWh\n3200 imp/kVArh\n2023").impPerKwh)
    }

    @Test
    fun readsSerialsOnlyWhenLabelled() {
        assertEquals("12345678", details("Meter No: 12345678").serial)
        assertEquals("SS1234567", details("Sl.No.\nSS 1234567").serial)
        assertEquals("1234567", details("S. No. 1234567").serial)
        assertEquals("1234567", details("Serial Number 1234567").serial)
        for (text in listOf("12345678", "CM/L-1234567", "Batch No 1234567", "Sr No 12", "Sr No 1234567\nMeter No 7654321"))
            assertNull(text, details(text).serial)
    }

    @Test
    fun readsPhases() {
        assertEquals(1, details("SINGLE PHASE").phases)
        assertEquals(1, details("1-Ph").phases)
        assertEquals(3, details("3 Phase 4 Wire").phases)
        assertEquals(3, details("3P4W").phases)
        assertNull(details("1 Phase / 3 Phase").phases)
        assertNull(details("13 phase").phases)
    }

    @Test
    fun tellsMetersFromOtherThings() {
        fun subject(text: String) = readMeterLabel(text).subject
        assertEquals(Subject.METER, subject("imp/kWh"))
        assertEquals(Subject.METER, subject("Static Energy Meter\n3 Phase 4 Wire"))
        assertEquals(Subject.UNCLEAR, subject(""))
        assertEquals(Subject.UNCLEAR, subject("00123.4 kWh"))
        assertEquals(Subject.UNCLEAR, subject("Refrigerator 230V 50Hz 1 Phase\n210 kWh/year\nSr No 1234567"))
        assertEquals(Subject.UNCLEAR, subject("Genus"))
    }

    @Test
    fun aBillIsNotEvidenceOfTheMeter() {
        val bill = "Smart Meter No 12345678\nGenus 1 Phase 2 Wire\nBill Date 01-12-2026\nDue Date 15-12-2026\nArrears 0"
        assertEquals(MeterLabel(Subject.BILL), readMeterLabel(bill))
    }

    @Test
    fun checksTypedPulseRates() {
        assertEquals(3200, parsePulseRate(" 3200 "))
        for (text in listOf("", "0", "32", "-3200", "3200.5", "999999")) assertNull(text, parsePulseRate(text))
    }

    @Test
    fun recordShowsWhatTheUserChanged() {
        val record = meterRecord(
            MeterLabel(Subject.METER, MeterDetails(serial = "1234567", impPerKwh = 3200)),
            MeterDetails(serial = "1234561")
        )
        assertEquals("1234567", record.getProperty("read.serial"))
        assertEquals("1234561", record.getProperty("confirmed.serial"))
        assertFalse(record.containsKey("confirmed.impPerKwh"))
        assertEquals("METER", record.getProperty("read.subject"))
    }
}
