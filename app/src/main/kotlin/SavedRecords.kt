package bijlicheck.vision.records

import bijlicheck.billing.complaint.Tracking
import bijlicheck.vision.bill.BillEntry
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.OwnReading
import bijlicheck.vision.bill.Supply
import bijlicheck.vision.bill.plainSerial
import bijlicheck.vision.pulse.Timing
import bijlicheck.vision.bill.Utility
import bijlicheck.vision.truth.Off
import bijlicheck.vision.truth.Verdict
import java.io.File
import java.io.IOException
import java.io.Serializable
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Properties

val INDIA: ZoneId = ZoneId.of("Asia/Kolkata")

/** Every saved file is named by its UTC time. */
val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmssSSS'Z'").withZone(ZoneOffset.UTC)

fun Instant.indiaDate(): LocalDate = atZone(INDIA).toLocalDate()

/** [id] is the file name without its ending. [leftOut] readings stay saved but are not used. */
data class MeterReading(val id: String, val serial: String?, val at: Instant, val kwh: BigDecimal, val leftOut: Boolean = false)

data class AppliancePreset(val name: String, val watts: BigDecimal, val hours: BigDecimal)

data class SavedBill(val id: String, val entry: BillEntry)

/** One meter swap: what the old meter ended on, what the new one started on, and whether the user was told. */
data class ReplacementRecord(
    val id: String, val at: Instant,
    val oldSerial: String?, val oldReading: BigDecimal?, val newSerial: String?, val newReading: BigDecimal?,
    val informed: Boolean?, val day: LocalDate?,
    val oldPhoto: String?, val sealsPhoto: String?
)

/** One pasted prepaid message kept as evidence, with what the parser recognized.
 * [source] keeps the raw text so nothing is lost in parsing. */
data class PrepaidRecord(
    val id: String, val at: Instant,
    val kind: String?, val amount: BigDecimal?,
    val day: LocalDate?, val balance: BigDecimal?, val units: BigDecimal?,
    val reference: String?, val source: String
)

/** A recorded power cut: when, where (state), when the balance had reached zero, holiday. */
data class CutRecord(
    val id: String, val at: Instant, val cutAt: Instant?,
    val state: String?, val zeroSince: LocalDate?, val holiday: Boolean?
)

// An absent serial must never compare equal to another absent serial.
internal fun String?.meterKey(): String? = plainSerial(orEmpty()).takeUnless {
    it in setOf("", "NA", "NONE", "UNKNOWN", "NOTGIVEN", "NULL")
}

internal val BillEntry.meterKey get() = text[BillField.METER].meterKey()

internal fun SavedTest.belongsTo(bill: BillEntry): Boolean {
    val key = bill.meterKey ?: return false
    val from = bill.date(BillField.FROM) ?: return false
    val to = bill.date(BillField.TO) ?: return false
    return serial.meterKey() == key && at.indiaDate() in from..to
}

data class SavedTest(
    val id: String, val at: Instant, val serial: String?, val impPerKwh: Int?,
    val offVideo: String?, val off: Off?, val mainSwitch: Boolean, val offPulses: Int?, val offSeconds: Int?,
    val loadVideo: String?, val label: String?, val verdict: Verdict?, val watts: String?, val metered: Int?, val high: Int?
)

data class SavedLetter(val id: String, val subject: String, val text: String, val tracking: Tracking) {
    val at: Instant get() = stampOf(id)!!
}

/** The hours are per day. [target] is what the household says it could manage. */
data class HomeAppliance(val name: String, val watts: BigDecimal, val hours: BigDecimal, val target: BigDecimal) : Serializable

/** What a bill can be compared with. */
fun ownReadings(readings: List<MeterReading>): List<OwnReading> = readings.filter { !it.leftOut }
    .mapNotNull { r -> r.serial?.let { OwnReading(it, r.at.indiaDate(), r.kwh, r.id) } }

private fun stampOf(id: String): Instant? = try {
    LocalDateTime.parse(id.substringAfter('-'), STAMP).toInstant(ZoneOffset.UTC)
} catch (_: DateTimeException) {
    null
}

/** Reads back what the user confirmed and saved. A file that cannot be read is skipped. */
class SavedRecords(private val folder: File) {

    fun file(name: String) = File(folder, name)

    fun readings(): List<MeterReading> = records("meter") { id, at, record ->
        record.decimal("confirmed.kwh")?.let { MeterReading(id, record.getProperty("confirmed.serial"), at, it, record.flag(LEFT_OUT) == true) }
    }

    // Date-only observations must never be mistaken for timestamped photos or used for forecasting.
    fun manualReadings(): List<MeterReading> = records("typed") { id, _, record ->
        val key = record.getProperty("serial").meterKey() ?: return@records null
        val day = record.getProperty("day")?.let(LocalDate::parse) ?: return@records null
        val units = record.decimal("kwh")?.takeIf { it.signum() >= 0 } ?: return@records null
        MeterReading(id, key, day.atStartOfDay(INDIA).toInstant(), units)
    }

    @Synchronized
    fun keepManual(reading: MeterReading, now: Instant): String {
        val serial = requireNotNull(reading.serial.meterKey())
        require(reading.kwh.signum() >= 0 && reading.at.indiaDate() <= now.indiaDate())
        Files.createDirectories(folder.toPath())
        var stamp = now
        while (file("typed-${STAMP.format(stamp)}.properties").exists()) stamp = stamp.plusMillis(1)
        val id = "typed-${STAMP.format(stamp)}"
        write(file("$id.properties"), Properties().apply {
            setProperty("serial", serial)
            setProperty("day", reading.at.indiaDate().toString())
            setProperty("kwh", reading.kwh.toPlainString())
        })
        return id
    }

    /** For a reading the user sees is wrong. The photo and its record are kept. */
    fun leaveOut(id: String, leaveOut: Boolean) {
        val file = file("$id.properties")
        write(file, load(file).apply { setProperty(LEFT_OUT, leaveOut.toString()) })
    }

    /** Newest billing period first. */
    fun bills(): List<SavedBill> = records("bill") { id, _, record ->
        SavedBill(
            id,
            BillEntry(
                BillField.entries.mapNotNull { field ->
                    record.getProperty("confirmed.${field.name.lowercase()}")?.let { field to it }
                }.toMap(),
                Utility.entries.find { it.name == record.getProperty("confirmed.utility") },
                Supply.entries.find { it.name == record.getProperty("confirmed.supply") },
                record.flag("confirmed.threePhase"), record.flag("confirmed.corporationArea"),
                record.flag("confirmed.actualReading"), record.flag("confirmed.everyCharge")
            )
        ).takeIf { it.entry.ready }
    }.sortedByDescending { it.entry.date(BillField.TO) }

    fun tests(): List<SavedTest> = records("test") { id, at, record ->
        fun whole(name: String) = record.decimal(name)?.toInt()
        // Older records never stored whether the baseline was uncertain. Keep the files,
        // but do not turn those results into fresh evidence without a repeat test.
        val timing = record.getProperty("off.timing")
        val reliable = timing == Timing.STEADY.name || (timing == Timing.NONE.name && whole("off.pulses") == 0)
        SavedTest(
            id, at, record.getProperty("serial"), whole("impPerKwh"),
            record.getProperty("off.video"), if (reliable) Off.entries.find { it.name == record.getProperty("off.result") } else Off.UNREADABLE,
            record.flag("off.mainSwitch") == true, whole("off.pulses"), whole("off.seconds"),
            record.getProperty("load.video"), record.getProperty("load.label"),
            Verdict.entries.find { reliable && it.name == record.getProperty("load.verdict") },
            record.getProperty("load.watts"), whole("load.meteredWatts"), whole("load.highWatts")
        )
    }.reversed()

    fun letters(): List<SavedLetter> = records("letter") { id, _, record ->
        fun date(name: String) = record.getProperty(name)?.let(LocalDate::parse)
        SavedLetter(
            id, record.getProperty("subject").orEmpty(), record.getProperty("text").orEmpty(),
            Tracking(record.getProperty("reference"), date("submitted"), date("reminder"), record.flag("closed") == true)
        )
    }.reversed()

    fun letterPage(id: String): String = file("$id.html").readText()

    fun keepLetter(subject: String, text: String, html: String, at: Instant = Instant.now()): SavedLetter {
        Files.createDirectories(folder.toPath())
        val letter = SavedLetter("letter-${STAMP.format(at)}", subject, text, Tracking())
        val page = file("${letter.id}.html")
        page.writeText(html)
        try {
            update(letter)
        } catch (e: IOException) {
            page.delete()
            throw e
        }
        return letter
    }

    fun update(letter: SavedLetter) = write(file("${letter.id}.properties"), Properties().apply {
        val tracking = letter.tracking
        for ((name, value) in mapOf(
            "subject" to letter.subject, "text" to letter.text, "reference" to tracking.reference,
            "submitted" to tracking.submitted, "reminder" to tracking.reminder, "closed" to tracking.closed
        )) if (value != null) setProperty(name, value.toString())
    })

    // Stable local filename without a raw serial or any user-controlled path component.
    private fun presetFile(bill: BillEntry): File? {
        val meter = bill.meterKey ?: return null
        val utility = bill.utility ?: return null
        val id = java.util.UUID.nameUUIDFromBytes("$utility/$meter".toByteArray())
        return file("appliancePreset-$id.properties")
    }

    fun preset(bill: BillEntry): AppliancePreset? {
        val path = presetFile(bill) ?: return null
        val data = try { load(path) } catch (_: IOException) { return null }
            catch (_: IllegalArgumentException) { return null }
        if (data.getProperty("meter") != bill.meterKey || data.getProperty("utility") != bill.utility?.name) return null
        return AppliancePreset(
            data.getProperty("name")?.takeIf { it.isNotBlank() } ?: return null,
            data.decimal("watts")?.takeIf { it in BigDecimal.ONE..10000.toBigDecimal() } ?: return null,
            data.decimal("hours")?.takeIf { it in BigDecimal.ZERO..24.toBigDecimal() } ?: return null
        )
    }

    fun updatePreset(bill: BillEntry, value: AppliancePreset?) {
        val path = requireNotNull(presetFile(bill))
        if (value == null) {
            Files.deleteIfExists(path.toPath())
            return
        }
        require(value.name.isNotBlank() && value.watts in BigDecimal.ONE..10000.toBigDecimal() &&
            value.hours in BigDecimal.ZERO..24.toBigDecimal())
        Files.createDirectories(folder.toPath())
        write(path, Properties().apply {
            setProperty("meter", requireNotNull(bill.meterKey))
            setProperty("utility", requireNotNull(bill.utility).name)
            setProperty("name", value.name.trim())
            setProperty("watts", value.watts.toPlainString())
            setProperty("hours", value.hours.toPlainString())
        })
    }

    /** Newest first. */
    fun replacements(): List<ReplacementRecord> = records("replacement") { id, at, record ->
        ReplacementRecord(
            id, at,
            record.getProperty("old.serial"), record.decimal("old.kwh"),
            record.getProperty("new.serial"), record.decimal("new.kwh"),
            record.flag("informed"), record.getProperty("day")?.let(LocalDate::parse),
            record.getProperty("old.photo"), record.getProperty("seals.photo")
        )
    }.reversed()

    /** Newest first. */
    fun prepaid(): List<PrepaidRecord> = records("prepaid") { id, at, record ->
        PrepaidRecord(
            id, at, record.getProperty("kind"), record.decimal("amount"),
            record.getProperty("day")?.let(LocalDate::parse), record.decimal("balance"),
            record.decimal("units"), record.getProperty("reference"), record.getProperty("source").orEmpty()
        )
    }.reversed()

    @Synchronized
    fun keepPrepaid(
        kind: String?, amount: BigDecimal?, day: LocalDate?, balance: BigDecimal?, units: BigDecimal?,
        reference: String?, source: String, now: Instant = Instant.now()
    ): String {
        require(source.isNotBlank() || amount != null)
        amount?.let { require(it.signum() > 0) }
        Files.createDirectories(folder.toPath())
        var stamp = now
        while (file("prepaid-${STAMP.format(stamp)}.properties").exists()) stamp = stamp.plusMillis(1)
        val id = "prepaid-${STAMP.format(stamp)}"
        write(file("$id.properties"), Properties().apply {
            for ((name, value) in mapOf(
                "kind" to kind, "amount" to amount?.toPlainString(), "day" to day?.toString(),
                "balance" to balance?.toPlainString(), "units" to units?.toPlainString(),
                "reference" to reference, "source" to source
            )) if (value != null) setProperty(name, value)
        })
        return id
    }

    /** Newest first. */
    fun cuts(): List<CutRecord> = records("cut") { id, at, record ->
        CutRecord(
            id, at, record.getProperty("cutAt")?.let(Instant::parse), record.getProperty("state"),
            record.getProperty("zeroSince")?.let(LocalDate::parse), record.flag("holiday")
        )
    }.reversed()

    @Synchronized
    fun keepCut(cutAt: Instant, state: String?, zeroSince: LocalDate?, holiday: Boolean?, now: Instant = Instant.now()): String {
        Files.createDirectories(folder.toPath())
        var stamp = now
        while (file("cut-${STAMP.format(stamp)}.properties").exists()) stamp = stamp.plusMillis(1)
        val id = "cut-${STAMP.format(stamp)}"
        write(file("$id.properties"), Properties().apply {
            setProperty("cutAt", cutAt.toString())
            for ((name, value) in mapOf(
                "state" to state, "zeroSince" to zeroSince?.toString(), "holiday" to holiday?.toString()
            )) if (value != null) setProperty(name, value)
        })
        return id
    }

    @Synchronized
    fun keepReplacement(
        oldSerial: String?, oldReading: BigDecimal?, newSerial: String?, newReading: BigDecimal?,
        informed: Boolean?, day: LocalDate?, oldPhoto: String?, sealsPhoto: String?, now: Instant = Instant.now()
    ): String {
        requireNotNull(oldReading).let { require(it.signum() >= 0) }
        requireNotNull(newReading).let { require(it.signum() >= 0) }
        Files.createDirectories(folder.toPath())
        var stamp = now
        while (file("replacement-${STAMP.format(stamp)}.properties").exists()) stamp = stamp.plusMillis(1)
        val id = "replacement-${STAMP.format(stamp)}"
        write(file("$id.properties"), Properties().apply {
            for ((name, value) in mapOf(
                "old.serial" to oldSerial, "old.kwh" to oldReading?.toPlainString(),
                "new.serial" to newSerial, "new.kwh" to newReading?.toPlainString(), "informed" to informed?.toString(),
                "day" to day?.toString(), "old.photo" to oldPhoto, "seals.photo" to sealsPhoto
            )) if (value != null) setProperty(name, value)
        })
        return id
    }

    fun appliances(): List<HomeAppliance> {
        val record = try {
            load(file(APPLIANCES))
        } catch (_: IOException) {
            return emptyList()
        }
        return generateSequence(0) { it + 1 }.map { n ->
            HomeAppliance(
                record.getProperty("$n.name") ?: return@map null, record.decimal("$n.watts") ?: return@map null,
                record.decimal("$n.hours") ?: return@map null, record.decimal("$n.target") ?: return@map null
            )
        }.takeWhile { it != null }.filterNotNull().toList()
    }

    fun keepAppliances(appliances: List<HomeAppliance>) {
        Files.createDirectories(folder.toPath())
        write(file(APPLIANCES), Properties().apply {
            appliances.forEachIndexed { n, it ->
                setProperty("$n.name", it.name)
                setProperty("$n.watts", it.watts.toPlainString())
                setProperty("$n.hours", it.hours.toPlainString())
                setProperty("$n.target", it.target.toPlainString())
            }
        })
    }

    /** Oldest first. */
    private fun <T : Any> records(kind: String, read: (String, Instant, Properties) -> T?): List<T> =
        folder.listFiles().orEmpty().filter { it.name.startsWith("$kind-") && it.extension == "properties" }
            .sortedBy { it.name }.mapNotNull { file ->
                val id = file.nameWithoutExtension
                try {
                    stampOf(id)?.let { read(id, it, load(file)) }
                } catch (_: IOException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                } catch (_: DateTimeException) {
                    null
                }
            }

    private fun load(file: File) = Properties().apply { file.bufferedReader().use { load(it) } }

    /** Written beside the old file first, so a full phone cannot leave half a record. */
    private fun write(file: File, record: Properties) {
        val new = File(file.path + ".new")
        try {
            new.bufferedWriter().use { record.store(it, null) }
            Files.move(new.toPath(), file.toPath(), REPLACE_EXISTING)
        } finally {
            new.delete()
        }
    }

    private fun Properties.decimal(name: String) = getProperty(name)?.toBigDecimalOrNull()
    private fun Properties.flag(name: String) = getProperty(name)?.toBooleanStrictOrNull()

    private companion object {
        const val LEFT_OUT = "leftOut"
        const val APPLIANCES = "appliances.properties"
    }
}
