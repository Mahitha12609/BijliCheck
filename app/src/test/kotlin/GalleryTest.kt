package bijlicheck.vision.camera

import bijlicheck.vision.pulse.PulseCount
import bijlicheck.vision.pulse.Timing
import bijlicheck.vision.records.indiaDate
import bijlicheck.vision.truth.Take
import bijlicheck.vision.truth.TestEntry
import bijlicheck.vision.truth.differentDays
import bijlicheck.vision.truth.testRecord
import bijlicheck.vision.truth.testTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.FileAlreadyExistsException
import java.time.Instant
import java.time.LocalDate
import java.util.Properties

class GalleryTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val now = Instant.parse("2026-12-19T06:00:00Z")
    private val saved by lazy { File(folder.root, "evidence") }
    private val store by lazy { CaptureStore(File(folder.root, "pending"), saved) }

    @Test
    fun readsWhenAPhotoWasTaken() {
        val taken = Instant.parse("2026-12-11T19:30:05Z")
        assertEquals(taken, photoTime("2026:12:12 01:00:05", null, now))
        assertEquals(taken, photoTime("2026:12:11 19:30:05", "+00:00", now))
        for (bad in listOf(null, "", "0000:00:00 00:00:00", "2026:13:40 01:00:00", "1970:01:01 00:00:00", "2027:01:01 00:00:00")) {
            assertNull(bad, photoTime(bad, null, now))
        }
        assertNull(photoTime("2026:12:12 01:00:05", "nonsense", now))
    }

    @Test
    fun readsWhenAFilmWasMade() {
        assertEquals(Instant.parse("2026-12-18T04:51:10Z"), filmTime("20261218T045110.000Z", now))
        // What a file without a date says.
        for (bad in listOf(null, "", "19040101T000000.000Z", "19700101T000000.000Z", "2026 12 18")) assertNull(bad, filmTime(bad, now))
    }

    @Test
    fun takesOnlyADayThatCanBeRight() {
        assertEquals(LocalDate.parse("2026-12-05"), pastDay("05-12-2026", now))
        assertEquals(LocalDate.parse("2026-12-19"), pastDay("19-12-2026 ", now))
        for (bad in listOf("", "20-12-2026", "31-02-2026", "05-12-1999", "soon")) assertNull(bad, pastDay(bad, now))
        for (day in listOf("2026-12-05", "2026-12-19").map(LocalDate::parse)) {
            assertEquals(day, onDay(day, now).indiaDate())
            assertTrue(onDay(day, now) <= now)
        }
    }

    @Test
    fun refusesSlowMotionAndTimeLapse() {
        assertTrue(wrongSpeed(240f, 1800, 60.0))
        assertTrue(wrongSpeed(5f, 1800, 60.0))
        assertFalse("240 frames a second shown at full speed", wrongSpeed(240f, 14_390, 60.0))
        assertFalse(wrongSpeed(30f, 1800, 60.0))
        assertFalse("60 asked for, 30 given in poor light", wrongSpeed(60f, 1800, 60.0))
        assertFalse("not stated", wrongSpeed(0f, 1800, 60.0))
    }

    @Test
    fun aGalleryPhotoIsFiledUnderTheDayItWasTaken() {
        fun photo(text: String) = store.newFile(Mode.PHOTO, now).apply { writeText(text) }
        val record = Properties().apply { setProperty("confirmed.kwh", "1100") }
        val taken = Instant.parse("2026-11-05T04:30:00Z")
        store.keep(photo("a"), record, taken)
        val reading = store.records.readings().single()
        assertEquals(taken, reading.at)
        assertEquals("a", File(saved, "${reading.id}.jpg").readText())
        // Choosing the same photo twice must not count it twice, or touch the first record.
        val second = photo("b")
        assertThrows(FileAlreadyExistsException::class.java) { store.keep(second, Properties(), taken) }
        assertTrue(second.exists())
        assertEquals(reading, store.records.readings().single())
    }

    @Test
    fun aTestFromTheGalleryNeverReplacesAnother() {
        repeat(2) { store.keepTest(emptyList(), Properties(), now) }
        assertEquals(2, store.records.tests().size)
    }

    private val count = PulseCount(50, Timing.STEADY, 60.0, 1.1)
    private fun at(day: String) = Instant.parse("${day}T10:00:00Z")

    @Test
    fun bothFilmsMustBeFromTheSameDay() {
        fun apart(off: Take, load: Take) = differentDays(TestEntry(off = off, load = load))
        val first = Take("a", count, true, at("2026-11-05"))
        assertFalse(apart(first, Take("b", count, true, at("2026-11-05").plusSeconds(600))))
        assertTrue(apart(first, Take("b", count, true, at("2026-11-06"))))
        assertFalse(apart(first, Take("b", count, true, null, "05-11-2026")))
        assertTrue(apart(first, Take("b", count, true, null, "06-11-2026")))
        assertTrue("one filmed now", apart(first, Take("b", count, false, Instant.now())))
        assertFalse("filmed here over midnight", apart(Take("a", count, false, at("2026-11-05")), Take("b", count, false, at("2026-11-06"))))
        assertTrue(Take("b", count, true).undated)
        assertFalse(Take("b", count).undated)
    }

    @Test
    fun aTestIsDatedByItsFilms() {
        val film = Take("b", count, true, at("2026-11-05"))
        assertEquals(at("2026-11-05"), testTime(TestEntry(off = film), now))
        assertEquals(LocalDate.parse("2026-11-05"), testTime(TestEntry(off = Take("a", count, true, null, "05-11-2026")), now).indiaDate())
        assertEquals(now, testTime(TestEntry(off = Take("a", count, false, at("2026-11-05"))), now))
        val record = testRecord(TestEntry(pulses = "3200", off = film, load = Take("c", count, true, null, "05-11-2026")), null)
        assertEquals("gallery file user", listOf("off.from", "off.dateFrom", "load.dateFrom").joinToString(" ", transform = record::getProperty))
        assertNull(testRecord(TestEntry(off = Take("a", count)), null).getProperty("off.from"))
    }
}
