package bijlicheck.vision.camera

import androidx.camera.video.VideoRecordEvent.Finalize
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
    fun ledVideoPrefersFastThenSteady() {
        assertEquals(60..60, ledFrameRate(listOf(15..30, 30..30, 30..60, 60..60)))
        assertEquals(30..30, ledFrameRate(listOf(7..30, 30..30, 24..24)))
        assertNull(ledFrameRate(emptyList()))
    }

    @Test
    fun timeLimitCountsAsCompleteButInterruptionDoesNot() {
        assertTrue(isComplete(Finalize.ERROR_NONE))
        assertTrue(isComplete(Finalize.ERROR_DURATION_LIMIT_REACHED))
        assertFalse(isComplete(Finalize.ERROR_SOURCE_INACTIVE))
        assertFalse(isComplete(Finalize.ERROR_INSUFFICIENT_STORAGE))
    }
}
