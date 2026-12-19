package bijlicheck.vision.truth

import bijlicheck.vision.pulse.PulseCount
import bijlicheck.vision.pulse.Timing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import kotlin.random.Random

class TruthTestTest {
    private val quiet = PulseCount(0, Timing.NONE, 60.0)

    /** What the phone would count in a minute if the meter saw [watts]. */
    private fun blinks(watts: Double, imp: Int = 3200, seconds: Double = 60.0): PulseCount {
        val spacing = 3_600_000 / (imp * watts)
        return PulseCount((seconds / spacing).toInt(), Timing.STEADY, seconds, spacing)
    }

    private fun entry(metered: Double, supply: String = "230", watts: String = "1000", volts: String = "230", off: PulseCount = quiet) =
        TestEntry(
            "123", "3200", false, Take("/a/led-1.mp4", off), watts, volts, supply, load = Take("/a/led-2.mp4", blinks(metered))
        )

    private fun verdict(entry: TestEntry) = judge(entry)!!.verdict

    @Test
    fun worksOutThePowerFromTheBlinks() {
        // 3200 blinks are 1 kWh, so one blink every 1.125 s is 1000 W.
        val count = PulseCount(53, Timing.STEADY, 60.0, 1.125)
        assertEquals(1000, judge(entry(1.0).copy(load = Take("v", count)))!!.metered)
        assertEquals(1030, judge(entry(1030.0))!!.metered)
    }

    @Test
    fun judgesTheMeter() {
        assertEquals(Verdict.NORMAL, verdict(entry(1030.0)))
        assertEquals(Verdict.NORMAL, verdict(entry(900.0)))
        assertEquals(Verdict.SLIGHTLY_HIGH, verdict(entry(1180.0)))
        assertEquals(Verdict.HIGH, verdict(entry(1300.0)))
        assertEquals(Verdict.SLIGHTLY_LOW, verdict(entry(800.0)))
        assertEquals(Verdict.LOW, verdict(entry(600.0)))
    }

    @Test
    fun allowsForAnUnknownVoltage() {
        assertEquals(Verdict.NORMAL, verdict(entry(1250.0, supply = "")))
        assertEquals(Verdict.HIGH, verdict(entry(1250.0)))
        assertEquals(Verdict.HIGH, verdict(entry(1500.0, supply = "")))
        assertTrue(judge(entry(1000.0, supply = ""))!!.catches > 2 * judge(entry(1000.0))!!.catches)
    }

    @Test
    fun correctsForTheVoltageAtTheMeter() {
        // At 200 V a 230 V heater draws 756 W, so 1000 W is far too much.
        assertEquals(Verdict.HIGH, verdict(entry(1000.0, supply = "200")))
        assertEquals(Verdict.NORMAL, verdict(entry(756.0, supply = "200")))
    }

    @Test
    fun pairsTheEndsOfALabelWithTwoRanges() {
        val result = judge(entry(2020.0, watts = "1850-2200", volts = "220-240"))!!
        assertEquals(Verdict.NORMAL, result.verdict)
        assertTrue(result.low > 1650 && result.high < 2350)
    }

    @Test
    fun doesNotBlameTheMeterForWhatWasStillOn() {
        val fridge = blinks(150.0)
        assertEquals(Off.BLINKING, checkOff(fridge))
        assertEquals(Verdict.NORMAL, verdict(entry(1200.0, off = fridge)))
        assertEquals(Verdict.SLIGHTLY_HIGH, verdict(entry(1200.0)))
    }

    /** Any honest meter, appliance and supply within their limits must pass, whatever the user could tell us. */
    @Test
    fun neverCallsAnHonestMeterWrong() {
        val random = Random(7)
        repeat(20_000) {
            val volts = random.nextDouble(207.0, 253.0)
            val label = random.nextInt(500, 3000)
            val imp = listOf(800, 1600, 3200, 6400).random(random)
            val background = random.nextDouble(0.0, 100.0)
            val actual = label * (volts / 230) * (volts / 230) * random.nextDouble(0.90, 1.05)
            val metered = (actual + background) * random.nextDouble(0.98, 1.02)
            // The first film catches the background as whole blinks only.
            val still = PulseCount((background * 60 * imp / 3_600_000).toInt(), Timing.STEADY, 60.0)
            val count = blinks(metered, imp)
            if (count.pulses < 4) return@repeat
            val shown = if (random.nextBoolean()) "" else "%.0f".format(volts)
            val entry = TestEntry(null, "$imp", false, Take("", still), "$label", "230", shown, load = Take("", count))
            assertEquals("$entry at $volts V", Verdict.NORMAL, verdict(entry))
        }
    }

    @Test
    fun looksAtTheEverythingOffFilm() {
        assertEquals(Off.QUIET, checkOff(quiet))
        assertEquals(Off.UNREADABLE, checkOff(PulseCount(1, Timing.UNSURE, 60.0)))
        assertEquals(Off.UNREADABLE, checkOff(PulseCount(2, Timing.UNSURE, 60.0)))
        assertNull(judge(entry(1600.0, off = PulseCount(2, Timing.UNSURE, 60.0))))
        assertEquals(Off.TOO_SHORT, checkOff(PulseCount(0, Timing.NONE, 12.0)))
        assertEquals(Off.UNREADABLE, checkOff(null))
        assertEquals(18.75, mostPower(quiet, 3200), 0.01)
    }

    @Test
    fun givesNoVerdictOnAWeakFilm() {
        for (count in listOf(
            null, quiet, PulseCount(50, Timing.UNSURE, 60.0, 1.1), PulseCount(9, Timing.STEADY, 10.0, 1.1)
        )) assertNull(judge(entry(1000.0).copy(load = Take("v", count))))
        assertNull(judge(entry(1000.0).copy(off = null)))
        assertNull(judge(entry(1000.0).copy(pulses = "")))
        assertNull(judge(entry(1000.0, watts = "60")))
        assertNull(judge(entry(1000.0, supply = "23")))
    }

    @Test
    fun readsApplianceLabels() {
        fun check(text: String, watts: IntRange?, volts: IntRange?) =
            assertEquals(text, ApplianceLabel(watts, volts), readApplianceLabel(text))
        check("PRESTIGE ELECTRIC KETTLE\n230V~ 50Hz 1500W\nMade in India", 1500..1500, 230..230)
        check("220-240V~ 50/60Hz 1850-2200W", 1850..2200, 220..240)
        check("Room Heater  2000 Watts  AC 230 V", 2000..2000, 230..230)
        check("Rated power: 2 kW", 2000..2000, null)
        check("1.5kW 230V", 1500..1500, 230..230)
        check("1,000 VV", 1000..1000, null)
        check("220V-240V 1000W", 1000..1000, 220..240)
        // Two settings, so the user has to say which one is on.
        check("Heater 1000W / 2000W 230V", null, 230..230)
        check("Annual use 1200 kWh 1500 VA 230V", null, 230..230)
        check("LED 9W 230V", null, 230..230)
        check("IS 302 Model W1000 110V", null, null)
        check("", null, null)
    }

    @Test
    fun checksWhatIsTyped() {
        assertEquals(1850..2200, parsePower(" 1850 - 2200 "))
        assertNull(parsePower("2200-1850"))
        assertNull(parsePower("1.5"))
        assertEquals(220..240, parseVolts("220-240"))
        assertNull(parseVolts("110"))
        assertEquals(231.4, parseSupply("231.4")!!, 0.0)
        assertFalse(TestEntry(pulses = "3200", watts = "1000", supply = "2300").ready)
        assertTrue(TestEntry(pulses = "3200", watts = "1000").ready)
    }

    @Test
    fun survivesBeingSavedWithTheScreen() {
        val entry = entry(1000.0).copy(read = ApplianceLabel(1000..1000, null))
        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).writeObject(entry) }.toByteArray()
        assertEquals(entry, ObjectInputStream(ByteArrayInputStream(bytes)).readObject())
    }

    @Test
    fun recordsTheWholeTest() {
        val record = testRecord(entry(1300.0).copy(label = "/a/appliance-1.jpg"), Place(25.5, 84.8, 12))
        assertEquals("led-2.mp4", record.getProperty("load.video"))
        assertEquals("appliance-1.jpg", record.getProperty("load.label"))
        assertEquals("HIGH", record.getProperty("load.verdict"))
        assertEquals("QUIET", record.getProperty("off.result"))
        assertEquals("25.5", record.getProperty("place.latitude"))
        assertNull(testRecord(entry(1300.0).copy(load = null), null).getProperty("load.watts"))
    }

    @Test fun contradictoryPulseMetadataCannotConfirmBlinking() {
        assertEquals(Off.UNREADABLE, checkOff(PulseCount(3, Timing.NONE, 60.0)))
    }
}
