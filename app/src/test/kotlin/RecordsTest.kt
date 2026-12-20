package bijlicheck.vision.records

import bijlicheck.billing.usage.Gap
import bijlicheck.billing.xray.Language
import bijlicheck.vision.bill.BillEntry
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.Supply
import bijlicheck.vision.bill.Utility
import bijlicheck.vision.bill.billRecord
import bijlicheck.vision.bill.checkBill
import bijlicheck.vision.pulse.PulseCount
import bijlicheck.vision.pulse.Timing
import bijlicheck.vision.truth.Take
import bijlicheck.vision.truth.TestEntry
import bijlicheck.vision.truth.testRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.Properties

class RecordsTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val records by lazy { SavedRecords(folder.root) }

    private fun at(date: String, time: String = "00:00") = Instant.parse("${date}T$time:00+05:30".let { java.time.OffsetDateTime.parse(it).toInstant().toString() })
    private fun reading(date: String, kwh: Number, serial: String? = "07612345678") =
        MeterReading("meter-${STAMP.format(at(date))}", serial, at(date), BigDecimal(kwh.toString()))

    private fun same(expected: String, actual: BigDecimal?) =
        assertTrue("expected $expected, got $actual", actual != null && (actual - expected.toBigDecimal()).abs() < "0.005".toBigDecimal())

    private val bill = BillEntry(
        mapOf(
            BillField.METER to "07612345678", BillField.LOAD to "2", BillField.FROM to "01-10-2026", BillField.TO to "01-11-2026",
            BillField.CLOSING to "1150", BillField.OPENING to "1000", BillField.MULTIPLIER to "1", BillField.UNITS to "150",
            BillField.FIXED to "130.00", BillField.ENERGY to "986.00", BillField.WHEELING to "240.00",
            BillField.TAXES to "208.96", BillField.ARREARS to "500", BillField.PAYABLE to "2064.96"
        ),
        Utility.MSEDCL, Supply.HOME, false, false, true, true
    )

    private fun save(name: String, record: Properties) =
        File(folder.root, "$name.properties").bufferedWriter().use { record.store(it, null) }

    @Test
    fun readsBackASavedBill() {
        save("bill-20261102T100000000Z", billRecord(null, bill, checkBill(bill, "x", emptyList())))
        File(folder.root, "bill-20261103T100000000Z.properties").writeText("confirmed.units=5")
        File(folder.root, "bill-broken.properties").writeText("confirmed.units=5")
        assertEquals(listOf(SavedBill("bill-20261102T100000000Z", bill)), records.bills())
    }

    @Test
    fun leavesOutAReadingWithoutLosingIt() {
        save("meter-20261102T100000000Z", Properties().apply { setProperty("confirmed.kwh", "1150"); setProperty("confirmed.make", "Genus") })
        assertFalse(records.readings().single().leftOut)
        records.leaveOut("meter-20261102T100000000Z", true)
        assertTrue(records.readings().single().leftOut)
        assertTrue("Genus" in File(folder.root, "meter-20261102T100000000Z.properties").readText())
        records.leaveOut("meter-20261102T100000000Z", false)
        assertFalse(records.readings().single().leftOut)
        assertEquals(1, folder.root.list()!!.size)
    }

    @Test
    fun keepsLettersAndAppliances() {
        val letter = records.keepLetter("Subject", "One\nदो = : #", "<html>", at("2026-11-05"))
        assertEquals(listOf(letter), records.letters())
        assertEquals("<html>", records.letterPage(letter.id))
        val sent = letter.copy(
            tracking = letter.tracking.recordSubmission("REF 1", LocalDate.parse("2026-11-06")).followUp(LocalDate.parse("2026-11-21"))
        )
        records.update(sent)
        assertEquals(listOf(sent), records.letters())
        assertTrue(records.appliances().isEmpty())
        val geyser = HomeAppliance("गीज़र", "2000".toBigDecimal(), "1.5".toBigDecimal(), "1".toBigDecimal())
        records.keepAppliances(listOf(geyser, geyser.copy(name = "Iron")))
        records.keepAppliances(listOf(geyser))
        assertEquals(listOf(geyser), records.appliances())
    }

    @Test
    fun worksOutUseBetweenPhotos() {
        val usage = homeUsage(listOf(reading("2026-11-03", 1160), reading("2026-11-05", 1170), reading("2026-11-08", 1182)), null, at("2026-11-08", "12:00"))
        assertEquals(listOf("12", "10", null), usage.rows.map { it.units?.toPlainString() })
        same("3", usage.rows[0].days)
        same("4.4", usage.perDay)
        same("132", usage.ahead!!.units)
        assertNull(usage.ahead!!.ends)
        assertNull(usage.ahead!!.money)
        assertTrue(homeUsage(emptyList(), bill, at("2026-11-08")).rows.isEmpty())
        assertNull(homeUsage(listOf(reading("2026-11-03", 1160)), bill, at("2026-11-08")).perDay)
    }

    @Test
    fun looksAheadToTheNextMeterReading() {
        // 5 units a day from the reading on the last bill.
        val photos = (0..9).map { reading("2026-11-%02d".format(it + 1), 1150 + it * 5) }
        val usage = homeUsage(photos, bill, at("2026-11-10", "09:00"))
        assertEquals(LocalDate.parse("2026-12-01"), usage.ahead!!.ends)
        same("150", usage.ahead!!.units)
        // 130 fixed + 100 x 3.96 + 50 x 10.80 + 150 x 1.60
        same("1306", usage.ahead!!.money)
        assertEquals(100 to LocalDate.parse("2026-11-21"), usage.slab)
        assertNull(usage.weekChange)
    }

    @Test
    fun comparesWeeksAndMonths() {
        val photos = listOf(
            reading("2026-10-01", 1000), reading("2026-11-01", 1150), reading("2026-11-08", 1180), reading("2026-11-15", 1225), reading("2026-12-01", 1300)
        )
        same("50", homeUsage(photos.take(4), bill, at("2026-11-15", "01:00")).weekChange)
        assertEquals(
            listOf(YearMonth.of(2026, 11) to 150, YearMonth.of(2026, 10) to 150),
            homeUsage(photos, bill, at("2026-12-02")).months.map { (month, units) -> month to units.toInt() }
        )
    }

    @Test
    fun aWrongReadingIsShownAndCanBeLeftOut() {
        val wrong = reading("2026-11-05", 117)
        val photos = listOf(reading("2026-11-03", 1160), wrong, reading("2026-11-08", 1182))
        val doubtful = homeUsage(photos, null, at("2026-11-08"))
        assertEquals(Gap.COUNTER_DECREASE, doubtful.rows[1].gap)
        assertTrue(doubtful.doubtful && doubtful.perDay == null && doubtful.ahead == null)
        val fixed = homeUsage(photos.map { if (it == wrong) it.copy(leftOut = true) else it }, null, at("2026-11-08"))
        assertEquals(listOf("22", null, null), fixed.rows.map { it.units?.toPlainString() })
        assertTrue(fixed.rows.all { it.gap == null })
    }

    @Test
    fun followsOneMeterOnly() {
        val mine = listOf(reading("2026-11-03", 1160), reading("2026-11-04", 1165, null))
        assertTrue(sameMeter(mine).isEmpty())
        val replaced = mine + reading("2026-11-05", 3, "NEW 123456")
        assertEquals(listOf(replaced.last()), sameMeter(replaced))
    }

    @Test
    fun startsTheMonthAtTheBilledReading() {
        assertEquals(LocalDate.parse("2026-12-01"), cycleStart(bill, LocalDate.parse("2026-12-19")))
        assertEquals(LocalDate.parse("2026-11-01"), cycleStart(bill, LocalDate.parse("2026-11-01")))
        val late = bill.copy(text = bill.text + (BillField.TO to "31-10-2026"))
        assertEquals(LocalDate.parse("2026-11-30"), cycleStart(late, LocalDate.parse("2026-12-19")))
        assertEquals(LocalDate.parse("2026-12-01"), cycleStart(null, LocalDate.parse("2026-12-19")))
    }

    private val heater = HomeAppliance("Heater", "1000".toBigDecimal(), "2".toBigDecimal(), "1".toBigDecimal())
    private val iron = HomeAppliance("Iron", "500".toBigDecimal(), "1".toBigDecimal(), "0.5".toBigDecimal())

    @Test
    fun pricesSavingsOnTheLastBill() {
        val plan = savings(listOf(iron, heater), emptyList(), bill, at("2026-12-19"))!!
        assertEquals(SavingBasis.LAST_BILL, plan.basis)
        // 150 units over 31 days is 145.16 a month. The heater saves 30 of them, all above 100 units.
        assertEquals(listOf(1, 0), plan.ranked.map { it.appliance })
        same("30", plan.ranked[0].units)
        same("372", plan.ranked[0].rupees)
        // Together they save 37.5 units, still all above 100.
        same("465", plan.together!!.rupees)
    }

    @Test
    fun usesTheForecastWhenThereIsOne() {
        val photos = (0..9).map { reading("2026-11-%02d".format(it + 1), 1150 + it * 5) }
        val plan = savings(listOf(heater), photos, bill, at("2026-11-10", "09:00"))!!
        assertEquals(SavingBasis.REST_OF_MONTH, plan.basis)
        assertEquals(20, plan.days)
        same("20", plan.ranked.single().units)
        same("248", plan.ranked.single().rupees)
        assertNull(plan.together)
        assertTrue(savings(listOf(heater.copy(watts = "9000".toBigDecimal())), photos, bill, at("2026-11-10", "09:00"))!!.tooMuch)
    }

    @Test
    fun countsUnitsWithoutABill() {
        val plan = savings(listOf(heater), emptyList(), null, at("2026-12-19"))!!
        assertEquals(SavingBasis.UNITS_ONLY, plan.basis)
        same("30", plan.ranked.single().units)
        assertNull(plan.ranked.single().rupees)
        assertNull(savings(emptyList(), emptyList(), bill, at("2026-12-19")))
        assertTrue(savings(listOf(heater.copy(hours = "20".toBigDecimal())), emptyList(), bill, at("2026-12-19"))!!.tooMuch)
    }

    @Test
    fun provisionalRatesGiveUnitsOnly() {
        val up = bill.copy(utility = Utility.PVVNL, supply = Supply.VILLAGE)
        val plan = savings(listOf(heater), emptyList(), up, at("2026-12-19"))!!
        assertEquals(SavingBasis.UNITS_ONLY, plan.basis)
        assertNull(plan.ranked.single().rupees)
        // A lifeline connection needs a year of use to price, so only units are given.
        assertEquals(SavingBasis.UNITS_ONLY, savings(listOf(heater), emptyList(), up.copy(supply = Supply.LOW_INCOME), at("2026-12-19"))!!.basis)
    }

    private fun testOf(watts: Double, off: PulseCount, mainSwitch: Boolean): SavedTest {
        val spacing = 3_600_000 / (3200 * watts)
        val entry = TestEntry(
            "07612345678", "3200", mainSwitch, Take("/x/led-1.mp4", off), "1000", "230", "230", "/x/appliance-1.jpg",
            load = Take("/x/led-2.mp4", PulseCount((60 / spacing).toInt(), Timing.STEADY, 60.0, spacing))
        )
        save("test-20261025T100000000Z", testRecord(entry, null))
        return records.tests().single()
    }

    @Test
    fun mismatchedOrMissingSerialNeverPricesReadings() {
        val now = at("2026-11-12")
        for (other in listOf("B", null, "  ", "N/A")) {
            val readings = listOf(reading("2026-11-10", 100, other), reading("2026-11-12", 110, other))
            assertNull(homeUsage(readings, bill, now).ahead?.money)
            assertEquals(SavingBasis.UNITS_ONLY, savings(listOf(heater), readings, bill, now)!!.basis)
        }
        val noSerial = bill.copy(text = bill.text - BillField.METER)
        val readings = listOf(reading("2026-11-10", 100), reading("2026-11-12", 110))
        assertNull(homeUsage(readings, noSerial, now).ahead?.money)
    }

    @Test
    fun billEvidenceRequiresMatchingSerialAndPeriod() {
        val test = testOf(1600.0, PulseCount(0, Timing.NONE, 60.0), true)
        fun included(item: SavedTest, entry: BillEntry = bill) =
            points(SavedBill("b", entry), emptyList(), listOf(item), Language.ENGLISH).any { it.aboutMeter }
        assertTrue(included(test))
        assertFalse(included(test.copy(serial = "B")))
        assertFalse(included(test.copy(serial = null)))
        assertFalse(included(test.copy(at = at("2026-11-05"))))
        assertFalse(included(test, bill.copy(text = bill.text - BillField.METER)))
    }

    @Test
    fun legacyUnqualifiedBaselineDoesNotBecomeComplaintEvidence() {
        save("test-20261025T100000000Z", Properties().apply {
            setProperty("off.result", "BLINKING")
            setProperty("off.mainSwitch", "true")
            setProperty("serial", "07612345678")
            setProperty("load.verdict", "HIGH")
        })
        val saved = records.tests().single()
        assertNull(saved.verdict)
        assertEquals(bijlicheck.vision.truth.Off.UNREADABLE, saved.off)
        assertTrue(points(null, emptyList(), listOf(saved), Language.ENGLISH).isEmpty())
    }

    @Test
    fun writesALetterInBothLanguages() {
        val test = testOf(1600.0, PulseCount(5, Timing.STEADY, 60.0, 11.0), true)
        val photos = listOf(reading("2026-11-05", 1100))
        for (language in Language.entries) {
            val all = points(SavedBill("bill-1", bill), photos, listOf(test), language)
            assertEquals(listOf(true, true, false, true, true), all.map { it.strong })
            assertEquals(listOf(false, false, false, true, true), all.map { it.aboutMeter })
            assertTrue(all[0].text, "₹986.00" in all[0].text && "₹936.00" in all[0].text)
            assertTrue(all[1].text, "1150" in all[1].text && "1100" in all[1].text && "05-11-2026" in all[1].text)
            assertEquals(photos[0].id + ".jpg", all[1].proofs.first().file)
            assertTrue(all[3].text, "5" in all[3].text && "60" in all[3].text)
            assertTrue(all[4].text, "1600" in all[4].text && "1000" in all[4].text)
            assertEquals(listOf(true, false, false), all[4].proofs.map { it.isPhoto })

            val words = write(all, bill, null, language)
            assertTrue("MSEDCL" in words.recipient && "01-10-2026" in words.body && "5. " in words.body)
            val page = draft(words.recipient, words.subject, words.body, "", "", language, all[1].proofs, emptyMap()).approve().html
            assertTrue("1100" in page && "home" !in page)
            assertTrue("A Kumar <x>" !in draft("a", "b", "c", "A Kumar <x>", "17001", language, emptyList(), emptyMap()).preview())
            assertTrue("17001" in draft("a", "b", "c", "", "17001", language, emptyList(), emptyMap()).preview())
        }
        val meterOnly = write(points(null, emptyList(), listOf(test), Language.ENGLISH), null, "123", Language.ENGLISH)
        assertTrue("test" in meterOnly.subject && "Meter number: 07612345678" in meterOnly.body && "bill" !in meterOnly.request)
    }

    @Test
    fun aGoodTestIsNotAComplaint() {
        assertTrue(points(null, emptyList(), listOf(testOf(1000.0, PulseCount(0, Timing.NONE, 60.0), true)), Language.ENGLISH).isEmpty())
        // Something left on at home is not the meter's fault.
        assertTrue(points(null, emptyList(), listOf(testOf(1000.0, PulseCount(5, Timing.STEADY, 60.0), false)), Language.ENGLISH).isEmpty())
        assertNotNull(records.tests().single().verdict)
    }

    @Test fun manualRecordsSurviveRestartWithoutCreatingPhotoEvidence() {
        val source = reading("2026-10-12", 1500)
        val now = at("2026-11-05")
        val id = records.keepManual(source, now)
        val other = records.keepManual(source.copy(serial = "B2"), now)
        assertTrue(id != other)
        val reopened = SavedRecords(folder.root)
        assertEquals(source.copy(id = id), reopened.manualReadings().first())
        assertTrue(reopened.readings().isEmpty())
        val current = SavedBill("bill-example", bill)
        assertEquals(points(current, emptyList(), emptyList(), Language.ENGLISH),
            points(current, reopened.manualReadings(), emptyList(), Language.ENGLISH))
    }

    @Test fun provisionalPricesAlsoStayOutOfForecastsAndSlabWarnings() {
        for (entry in listOf(bill.copy(utility = Utility.APEPDCL),
            bill.copy(utility = Utility.PVVNL, supply = Supply.VILLAGE))) {
            val usage = homeUsage(listOf(reading("2026-10-01", 1000), reading("2026-10-09", 1100)),
                entry, at("2026-10-10"))
            assertNotNull(usage.ahead)
            assertNull(usage.ahead?.money)
            assertNull(usage.slab)
        }
    }

    @Test
    fun keepsAReplacementRecord() {
        val old = BigDecimal("4827.3")
        val id = records.keepReplacement("OLD-123", old, "NEW-456", "0.5".toBigDecimal(), false,
            LocalDate.parse("2026-12-15"), "meter-a.jpg", "meter-b.jpg", at("2026-12-16"))
        val saved = records.replacements().single()
        assertEquals(id, saved.id)
        assertEquals("OLD-123", saved.oldSerial)
        assertEquals(old, saved.oldReading)
        assertEquals(BigDecimal("0.5"), saved.newReading)
        assertEquals(false, saved.informed)
        assertEquals(LocalDate.parse("2026-12-15"), saved.day)
        assertEquals("meter-a.jpg", saved.oldPhoto)
        assertEquals("meter-b.jpg", saved.sealsPhoto)
        assertTrue(records.readings().isEmpty())
        val before = records.replacements().size
        assertThrows(IllegalArgumentException::class.java) {
            records.keepReplacement("O", BigDecimal("-1"), "N", BigDecimal.ONE, true, null, null, null, at("2026-12-17"))
        }
        assertEquals(before, records.replacements().size)
    }

    @Test
    fun keepsPrepaidAndCutRecords() {
        val id = records.keepPrepaid(
            "DEDUCTION", "55".toBigDecimal(), LocalDate.parse("2026-12-03"), "455".toBigDecimal(),
            "9".toBigDecimal(), "S2", "(Sample message) Deducted Rs 55", at("2026-12-03")
        )
        val events = records.prepaid()
        assertEquals(1, events.size)
        val saved = events.single()
        assertEquals(id, saved.id)
        assertEquals("DEDUCTION", saved.kind)
        assertEquals("55".toBigDecimal(), saved.amount)
        assertEquals(LocalDate.parse("2026-12-03"), saved.day)
        assertEquals("455".toBigDecimal(), saved.balance)
        assertEquals("9".toBigDecimal(), saved.units)
        assertEquals("S2", saved.reference)
        assertTrue(saved.source.contains("Deducted"))
        assertThrows(IllegalArgumentException::class.java) {
            records.keepPrepaid(null, null, null, null, null, null, "  ", at("2026-12-04"))
        }
        assertEquals(1, records.prepaid().size)
        val cutAt = at("2026-12-05", "10:30")
        records.keepCut(cutAt, "UP", LocalDate.parse("2026-12-02"), null, at("2026-12-05"))
        val cut = records.cuts().single()
        assertEquals(cutAt, cut.cutAt)
        assertEquals("UP", cut.state)
        assertEquals(LocalDate.parse("2026-12-02"), cut.zeroSince)
        assertNull(cut.holiday)
        assertTrue(records.readings().isEmpty())
    }

    @Test fun disputedHigherSlabDoesNotGenerateAPriceAlert() {
        val photos = (0..9).map { reading("2026-11-%02d".format(it + 1), 1150 + it * 15) }
        val usage = homeUsage(photos, bill, at("2026-11-10", "09:00"))
        assertNotNull(usage.ahead)
        assertNull(usage.ahead?.money)
        assertNull(usage.slab)
    }
}
