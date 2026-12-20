package bijlicheck.vision.camera

import androidx.camera.video.VideoRecordEvent.Finalize
import bijlicheck.vision.bill.OwnReading
import bijlicheck.vision.records.ownReadings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.time.Instant
import java.time.LocalDate
import java.util.Properties

class CaptureTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val at = Instant.parse("2026-12-19T18:45:07.042Z")
    private val saved by lazy { File(folder.root, "evidence") }
    private val store by lazy { CaptureStore(File(folder.root, "pending"), saved) }

    @Test
    fun namesCarryUtcTimeAndType() {
        assertEquals("meter-20261219T184507042Z.jpg", store.newFile(Mode.PHOTO, at).name)
        assertEquals("led-20261219T184507042Z.mp4", store.newFile(Mode.LED, at).name)
    }

    @Test
    fun keepingMovesTheCapture() {
        val pending = store.newFile(Mode.PHOTO, at).apply { writeText("photo") }
        val kept = store.keep(pending)
        assertEquals(saved, kept.parentFile)
        assertEquals("photo", kept.readText())
        assertFalse(pending.exists())
    }

    @Test
    fun keepingNeverOverwritesEvidence() {
        store.keep(store.newFile(Mode.PHOTO, at).apply { writeText("first") })
        val second = store.newFile(Mode.PHOTO, at).apply { writeText("second") }
        assertThrows(FileAlreadyExistsException::class.java) { store.keep(second) }
        assertEquals("first", File(saved, second.name).readText())
        assertTrue(second.exists())
    }

    @Test
    fun recordIsKeptBesideThePhotoAndSurvivesAClash() {
        val record = Properties().apply { setProperty("confirmed.serial", "1234567") }
        store.keep(store.newFile(Mode.PHOTO, at).apply { writeText("first") }, record)
        val second = store.newFile(Mode.PHOTO, at).apply { writeText("second") }
        assertThrows(FileAlreadyExistsException::class.java) { store.keep(second, Properties()) }
        val stored = Properties().apply {
            File(saved, "${second.nameWithoutExtension}.properties").reader().use { load(it) }
        }
        assertEquals("1234567", stored.getProperty("confirmed.serial"))
    }

    @Test
    fun readingsComeFromConfirmedMeterPhotos() {
        fun save(mode: Mode, time: String, vararg values: Pair<String, String>) = store.keep(
            store.newFile(mode, Instant.parse(time)).apply { writeText("x") },
            Properties().apply { values.forEach { (key, value) -> setProperty(key, value) } }
        )
        assertTrue(ownReadings(store.records.readings()).isEmpty())
        // 18:45 UTC is already the next day in India.
        save(Mode.PHOTO, "2026-12-19T18:45:07.042Z", "confirmed.serial" to "1234567", "confirmed.kwh" to "4827.3")
        save(Mode.PHOTO, "2026-12-20T10:00:00.000Z", "confirmed.serial" to "1234567", "read.kwh" to "9999")
        save(Mode.BILL, "2026-12-21T10:00:00.000Z", "confirmed.serial" to "1234567", "confirmed.kwh" to "1")
        File(saved, "meter-unknown.properties").writeText("confirmed.serial=1\nconfirmed.kwh=2")
        assertEquals(
            listOf(OwnReading("1234567", LocalDate.parse("2026-12-20"), "4827.3".toBigDecimal(), "meter-20261219T184507042Z")),
            ownReadings(store.records.readings())
        )
    }

    @Test
    fun keepsATestInOnePiece() {
        val films = listOf(at, at.plusSeconds(90)).map { store.newFile(Mode.LED, it).apply { writeText("film") } }
        val record = Properties().apply { setProperty("serial", "1234567") }
        // The second film goes missing, so no record may claim the test is complete.
        films[1].delete()
        assertThrows(IOException::class.java) { store.keepTest(films, record, at) }
        assertFalse(saved.list()!!.any { it.startsWith("test-") })
        films[1].writeText("film")
        store.keepTest(films, record, at)
        assertEquals(
            setOf("led-20261219T184507042Z.mp4", "led-20261219T184637042Z.mp4", "test-20261219T184507042Z.properties"),
            saved.list()!!.toSet()
        )
        assertTrue(store.records.readings().isEmpty())
        assertEquals(1, store.records.tests().size)
    }

    @Test
    fun remembersTheLastMeterWithAPulseRate() {
        assertNull(store.lastMeter())
        for ((seconds, values) in listOf(
            0L to mapOf("confirmed.serial" to "1", "confirmed.impPerKwh" to "1600"),
            60L to mapOf("confirmed.serial" to "2", "confirmed.impPerKwh" to "3200"),
            120L to mapOf("confirmed.serial" to "3", "read.impPerKwh" to "800")
        )) store.keep(
            store.newFile(Mode.PHOTO, at.plusSeconds(seconds)).apply { writeText("x") },
            Properties().apply { putAll(values) }
        )
        assertEquals(SavedMeter("2", 3200), store.lastMeter())
    }

    @Test
    fun ledVideoPrefersFastThenSteady() {
        assertEquals(60..60, ledFrameRate(listOf(15..30, 30..30, 30..60, 60..60)))
        assertEquals(30..30, ledFrameRate(listOf(7..30, 30..30, 24..24)))
        assertNull(ledFrameRate(emptyList()))
    }

    @Test
    fun wipingEmptiesEveryCaptureAndLeavesStorageUsable() {
        store.keep(store.newFile(Mode.PHOTO, at).apply { writeText("photo") }, Properties().apply { setProperty("a", "1") })
        store.keep(store.newFile(Mode.BILL, at.plusSeconds(1)).apply { writeText("bill") }, Properties().apply { setProperty("b", "2") })
        assertTrue(store.wipe() >= 4)
        assertTrue(store.records.bills().isEmpty())
        assertTrue(store.records.readings().isEmpty())
        assertTrue(store.records.letters().isEmpty())
        assertTrue(store.records.tests().isEmpty())
        assertTrue(saved.listFiles().orEmpty().isEmpty())
        assertEquals(0, store.wipe())
        // Storage still works after the wipe and nothing is left from before.
        val freshFile = store.newFile(Mode.PHOTO, at.plusSeconds(2)).apply { writeText("new") }
        val fresh = store.keep(freshFile, Properties())
        assertEquals(
            listOf(freshFile.name, "${freshFile.nameWithoutExtension}.properties"),
            saved.listFiles().orEmpty().map { it.name }.sorted()
        )
        assertEquals("new", fresh.readText())
    }

    @Test
    fun timeLimitCountsAsCompleteButInterruptionDoesNot() {
        assertTrue(isComplete(Finalize.ERROR_NONE))
        assertTrue(isComplete(Finalize.ERROR_DURATION_LIMIT_REACHED))
        assertFalse(isComplete(Finalize.ERROR_SOURCE_INACTIVE))
        assertFalse(isComplete(Finalize.ERROR_INSUFFICIENT_STORAGE))
    }
}
