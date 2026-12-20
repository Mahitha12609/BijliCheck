package bijlicheck.vision.records

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.util.Properties

class EvidencePackTest {

    private fun folder(): File = Files.createTempDirectory("evidence").toFile().also { it.deleteOnExit() }

    @Test
    fun emptyRecordsSayNoEvidence() {
        val lines = EvidencePack.packLines(SavedRecords(folder()))
        assertTrue(lines.contains("No saved evidence yet."))
    }

    @Test
    fun packsPrepaidCutAndLetterLines() {
        val records = SavedRecords(folder())
        val now = Instant.parse("2026-12-16T06:00:00Z")
        records.keepPrepaid(
            "recharge", BigDecimal("500"), LocalDate.parse("2026-12-12"), BigDecimal("42.5"), null,
            null, "Airtel: recharge of Rs 500", now
        )
        records.keepCut(Instant.parse("2026-12-15T13:00:00Z"), "Uttar Pradesh", LocalDate.parse("2026-12-10"), false, now.plusSeconds(1))
        records.keepLetter("wrong charge", "My bill shows an extra fixed charge.", "<p>bill</p>", now.plusSeconds(2))
        val lines = EvidencePack.packLines(records)
        assertTrue(lines.any { it.contains("Prepaid recharge Rs 500") && it.contains("balance Rs 42.5") })
        assertTrue(lines.any { it.contains("Power cut") && it.contains("Uttar Pradesh") })
        assertTrue(lines.any { it.contains("Complaint letter: My bill shows an extra fixed charge.") })
    }

    @Test
    fun packsMeterTestLine() {
        val folder = folder()
        Files.createDirectories(folder.toPath())
        Properties().apply {
            setProperty("serial", "MP123")
            setProperty("impPerKwh", "3200")
            setProperty("off.timing", "STEADY")
            setProperty("off.pulses", "0")
            setProperty("off.result", "QUIET")
            setProperty("off.mainSwitch", "true")
            setProperty("off.seconds", "120")
            setProperty("load.verdict", "NORMAL")
        }.store(File(folder, "test-20261214T100000000Z.properties").outputStream(), null)
        val lines = EvidencePack.packLines(SavedRecords(folder))
        val testLine = lines.first { it.startsWith("Meter test on") }
        assertTrue(testLine.contains("verdict NORMAL"))
        assertTrue(testLine.contains("everything-off film QUIET"))
        assertTrue(testLine.contains("meter MP123"))
    }

    @Test
    fun packsReplacementAndManualReadingLines() {
        val records = SavedRecords(folder())
        val now = Instant.parse("2026-12-16T06:00:00Z")
        records.keepReplacement(
            "MPOLD", BigDecimal("1234"), "MPNEW", BigDecimal("0"), true, LocalDate.parse("2026-12-14"),
            null, null, now
        )
        records.keepManual(MeterReading("m", "MPNEW", now, BigDecimal("45.6")), now.plusSeconds(1))
        val lines = EvidencePack.packLines(records)
        assertTrue(lines.any { it.contains("Meter replacement: old MPOLD to new MPNEW") && it.contains("told: true") })
        assertTrue(lines.any { it.contains("Reading MPNEW 45.6 kWh") })
    }
}
