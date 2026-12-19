package bijlicheck.vision.camera

import bijlicheck.vision.bill.BillEntry
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.Supply
import bijlicheck.vision.bill.Utility
import bijlicheck.vision.meter.parseReading
import bijlicheck.vision.records.*
import java.io.Serializable
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Fictional paper bills and dated observations only. No camera, storage or screening results. */
internal fun sampleHousehold(): Saved {
    val meter = "DEMO-014"
    fun bill(id: String, from: String, to: String, start: Int, end: Int, amount: Int) =
        SavedBill(id, BillEntry(mapOf(
            BillField.METER to meter, BillField.FROM to from, BillField.TO to to,
            BillField.OPENING to start.toString(), BillField.CLOSING to end.toString(),
            BillField.UNITS to (end - start).toString(), BillField.PAYABLE to amount.toString(),
            BillField.LOAD to "3", BillField.MULTIPLIER to "1"
        ), Utility.MSEDCL, Supply.HOME, false, false, true, false))
    fun reading(day: String, value: Int) =
        MeterReading("example-$day", meter, Instant.parse("2026-${day}T04:30:00Z"), value.toBigDecimal())
    return Saved(
        bills = listOf(bill("example-current", "01-10-2026", "06-11-2026", 4240, 4564, 3810),
            bill("example-earlier", "01-09-2026", "01-10-2026", 4000, 4240, 2590)),
        readings = listOf(reading("09-01", 4000), reading("10-01", 4240), reading("11-06", 4564))
    )
}

internal fun SavedBill.accepts(earlier: SavedBill): Boolean {
    val start = entry.date(BillField.FROM) ?: return false
    val end = earlier.entry.date(BillField.TO) ?: return false
    return id != earlier.id && entry.meterKey != null && entry.meterKey == earlier.entry.meterKey &&
        entry.utility != null && entry.utility == earlier.entry.utility && end <= start
}

internal fun SavedBill.duration() = ChronoUnit.DAYS.between(entry.date(BillField.FROM), entry.date(BillField.TO))

internal data class ManualObservation(val value: String, val date: LocalDate, val meter: String) : Serializable {
    fun forBill(bill: SavedBill, today: LocalDate): MeterReading? {
        val serial = meter.meterKey() ?: return null
        if (serial != bill.entry.meterKey || date > today) return null
        val units = parseReading(value) ?: return null
        // The input is date-only. The engine compares calendar days in India.
        return MeterReading("typed-$date", serial, date.atStartOfDay(INDIA).toInstant(), units)
    }
}

internal data class ChangeAnswers(
    val morePeople: Boolean? = null, val newAppliance: Boolean? = null, val moreHours: Boolean? = null,
    val applianceName: String = "", val watts: String = "", val before: String = "",
    val after: String = "", val days: String = "", val nothingChanged: Boolean = false,
    val unsure: Boolean = false
) : Serializable {
    val estimating get() = newAppliance == true || moreHours == true
    val hasNumbers get() = listOf(watts, before, after, days).any { it.isNotBlank() }
    fun change(duration: Long): UsageChange? {
        if (!estimating || applianceName.isBlank()) return null
        val power = parseReading(watts)?.takeIf { it >= BigDecimal.ONE && it <= 10000.toBigDecimal() } ?: return null
        val old = if (newAppliance == true) BigDecimal.ZERO else parseReading(before) ?: return null
        val now = parseReading(after) ?: return null
        val count = days.toIntOrNull() ?: return null
        if (now <= old || now > 24.toBigDecimal() || count < 1 || count > duration) return null
        return UsageChange(applianceName.trim(), power, old, now, count)
    }
}

internal fun sampleAnswers(name: String) = ChangeAnswers(
    moreHours = true, applianceName = name, watts = "1000", before = "1", after = "2", days = "36"
)

internal fun guidedInput(
    saved: Saved, current: SavedBill, prior: SavedBill?, confirmed: Boolean,
    selected: Set<String>, typed: ManualObservation?, answers: ChangeAnswers, today: LocalDate
): InvestigationInput {
    val key = current.entry.meterKey
    val earlier = prior?.takeIf { confirmed && current.accepts(it) }
    val manual = typed?.forBill(current, today)?.takeIf { it.id in selected }
    val readings = saved.readings.filter {
        key != null && it.serial.meterKey() == key && it.id in selected && !it.leftOut
    } + listOfNotNull(manual)
    return InvestigationInput(current, listOfNotNull(earlier), readings,
        saved.tests.filter { it.belongsTo(current.entry) }, listOfNotNull(answers.change(current.duration())))
}

// Reusing a rating never implies that the appliance ran for any days on this bill.
internal fun ChangeAnswers.usePreset(value: AppliancePreset) = copy(
    applianceName = value.name, watts = value.watts.toPlainString(), before = value.hours.toPlainString(),
    after = "", days = "", newAppliance = false, moreHours = true, nothingChanged = false, unsure = false
)

internal fun InvestigationInput.complaintPhotos(): List<MeterReading> {
    val start = previous.firstOrNull()?.entry?.date(BillField.FROM) ?: current.entry.date(BillField.FROM)
        ?: return emptyList()
    return readings.filter { !it.leftOut && it.at.indiaDate() >= start && current.entry.meterKey != null &&
        it.serial.meterKey() == current.entry.meterKey }.groupBy { it.at.indiaDate() }.values
        .filter { group -> group.map { it.kwh.stripTrailingZeros() }.distinct().size == 1 }
        .flatten().filterNot { it.id.startsWith("typed-") }
}

internal fun InvestigationInput.hasComplaintEvidence() =
    points(current, complaintPhotos(), tests, bijlicheck.billing.xray.Language.ENGLISH).any { it.strong }
