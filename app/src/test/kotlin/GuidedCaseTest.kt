package bijlicheck.vision.camera

import bijlicheck.billing.xray.Language
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.Utility
import bijlicheck.vision.records.*
import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.time.LocalDate

class GuidedCaseTest {
    private val data = sampleHousehold()
    private val current = data.bills.first()
    private val prior = data.bills.last()
    private val today = LocalDate.of(2026, 12, 19)
    private val ids = data.readings.map { it.id }.toSet()

    private fun inputs(answer: ChangeAnswers = sampleAnswers("Water heater")) =
        guidedInput(data, current, prior, true, ids, null, answer, today)

    @Test fun sampleComputesTheSplitAndUsesNoRealEvidence() {
        assertTrue(data.tests.isEmpty() && data.letters.isEmpty() && data.appliances.isEmpty())
        val input = inputs()
        assertEquals(3, input.readings.size)
        val result = investigate(input)
        val old = result.previous!!
        val now = result.current!!
        assertEquals(30L, old.days)
        assertEquals(36L, now.days)
        assertEquals("8", old.dailyKWh.short())
        assertEquals("9", now.dailyKWh.short())
        assertEquals("48", result.extraDaysKWh!!.short())
        assertEquals("36", result.paceChangeKWh!!.short())
        assertEquals("84", (now.kWh - old.kWh).short())
        assertTrue(result.billCheck!!.wrong.isEmpty())
        assertEquals(NextAction.COMPARE_DAILY_USE, result.nextAction)
        assertTrue(result.findings.any { it.cause == Cause.HOUSEHOLD_CHANGE && it.confidence == Confidence.POSSIBLE })
        assertFalse(result.findings.any { it.cause == Cause.METER_SCREENING })
        val edited = input.copy(current = current.copy(entry = current.entry.copy(
            text = current.entry.text + (BillField.UNITS to "288"))))
        assertEquals("0", investigate(edited).paceChangeKWh!!.short())
    }

    @Test fun hindiUsesSameCalculationsAndLocalisedExplanations() {
        val input = inputs(sampleAnswers("हीटर"))
        val en = investigate(input)
        val hi = investigateLocalized(input, Language.HINDI)
        assertEquals(en.nextAction, hi.nextAction)
        assertEquals(en.findings.map { it.cause }, hi.findings.map { it.cause })
        assertEquals(en.extraDaysKWh, hi.extraDaysKWh)
        assertEquals(en.paceChangeKWh, hi.paceChangeKWh)
        hi.findings.forEach {
            assertTrue(it.evidence, it.evidence.any { c -> c in 'अ'..'ह' })
            assertTrue(it.limitation, it.limitation.any { c -> c in 'अ'..'ह' })
        }
    }

    @Test fun separateOrUnconfirmedAccountsNeverSupplyAPreviousPeriod() {
        assertTrue(current.accepts(prior))
        assertFalse(current.accepts(current))
        assertFalse(current.accepts(prior.copy(entry = prior.entry.copy(utility = Utility.PVVNL))))
        for (other in listOf("", "unknown", "DEMO-015")) {
            val bill = prior.copy(entry = prior.entry.copy(text = prior.entry.text + (BillField.METER to other)))
            assertFalse(current.accepts(bill))
        }
        val unconfirmed = guidedInput(data, current, prior, false, emptySet(), null, ChangeAnswers(), today)
        assertNull(investigate(unconfirmed).previous)
        assertTrue(unconfirmed.readings.isEmpty() && unconfirmed.changes.isEmpty())
    }

    @Test fun manualReadingReachesEngineWithoutAPhotoAndCanBeRemoved() {
        val typed = ManualObservation("4001.2", today, "DEMO014")
        val id = typed.forBill(current, today)!!.id
        val input = guidedInput(Saved(), current, null, false, setOf(id), typed, ChangeAnswers(), today)
        assertEquals("4001.2", input.readings.single().kwh.toPlainString())
        assertEquals(NextAction.VERIFY_READING, investigate(input).nextAction)
        assertTrue(guidedInput(Saved(), current, null, false, emptySet(), typed, ChangeAnswers(), today).readings.isEmpty())
        assertNull(typed.copy(meter = "OTHER").forBill(current, today))
        assertNull(typed.copy(date = today.plusDays(1)).forBill(current, today))
        listOf("", "-1", "1.2.3", "1e4").forEach { assertNull(typed.copy(value = it).forBill(current, today)) }
    }

    @Test fun householdAnswersAreNotAssumedLoads() {
        assertTrue(inputs(ChangeAnswers(morePeople = true, moreHours = true)).changes.isEmpty())
        val example = sampleAnswers("Heater")
        for (bad in listOf(example.copy(before = "5"), example.copy(after = "25"), example.copy(days = "37"),
            example.copy(days = "0"), example.copy(watts = "-1"), example.copy(applianceName = ""))) {
            assertNull(bad.change(current.duration()))
        }
        assertEquals("0", example.copy(newAppliance = true).change(36)!!.previousHoursPerDay.toPlainString())
    }

    @Test fun savedFormStateCanBeRecreated() {
        val state = listOf(sampleAnswers("Heater"), ManualObservation("23", today, "AB"))
        val bytes = ByteArrayOutputStream()
        ObjectOutputStream(bytes).use { it.writeObject(state) }
        assertEquals(state, ObjectInputStream(bytes.toByteArray().inputStream()).use { it.readObject() })
    }

    @Test fun galleryLimitStopsTheStreamBeforeWritingExcessBytes() {
        val bytes = ByteArray(65537)
        val output = ByteArrayOutputStream()
        copyGallery(bytes.inputStream(), output, bytes.size.toLong())
        assertEquals(bytes.size, output.size())
        output.reset()
        assertThrows(IOException::class.java) { copyGallery(bytes.inputStream(), output, 65536L) }
        assertEquals(65536, output.size())
    }

    @Test fun longerBillAloneDoesNotOfferComplaintAndConflictingPhotosAreExcluded() {
        val input = inputs()
        assertFalse(input.hasComplaintEvidence())
        val wrong = input.readings.last().copy(id = "meter-bad", at = input.readings.last().at.plusSeconds(86400),
            kwh = 100.toBigDecimal())
        val conflict = input.copy(readings = input.readings + wrong)
        assertTrue(conflict.hasComplaintEvidence())
        assertFalse(conflict.copy(readings = conflict.readings +
            wrong.copy(id = "typed-2", kwh = 4570.toBigDecimal())).hasComplaintEvidence())
    }

    @Test fun reuseRequiresFreshHoursAndDaysAndIsScopedToTheMeterAndUtility() {
        val folder = java.nio.file.Files.createTempDirectory("household").toFile()
        try {
            val store = SavedRecords(folder)
            val preset = AppliancePreset("Heater", 1000.toBigDecimal(), 1.toBigDecimal())
            store.updatePreset(prior.entry, preset)
            val loaded = SavedRecords(folder).preset(current.entry)
            assertEquals(preset, loaded)
            assertNull(store.preset(current.entry.copy(utility = Utility.PVVNL)))
            for (serial in listOf("other", "")) {
                assertNull(store.preset(current.entry.copy(text = current.entry.text + (BillField.METER to serial))))
            }
            val reused = sampleAnswers("Old").usePreset(loaded!!)
            assertNull(reused.change(36))
            val changes = reused.copy(after = "2", days = "36")
            assertTrue(investigate(inputs(changes)).findings.any {
                it.cause == Cause.HOUSEHOLD_CHANGE && "36 kWh" in it.evidence })
            store.updatePreset(current.entry, preset.copy(name = "Updated"))
            assertEquals("Updated", store.preset(current.entry)?.name)
            store.updatePreset(current.entry, null)
            assertNull(SavedRecords(folder).preset(current.entry))
        } finally { folder.deleteRecursively() }
    }
}
