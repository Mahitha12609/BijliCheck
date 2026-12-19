package bijlicheck.vision.truth

import bijlicheck.vision.camera.onDay
import bijlicheck.vision.camera.pastDay
import bijlicheck.vision.meter.parsePulseRate
import bijlicheck.vision.pulse.PulseCount
import bijlicheck.vision.pulse.Timing
import bijlicheck.vision.records.indiaDate
import java.io.Serializable
import java.time.Instant
import java.time.LocalDate
import java.util.Properties
import kotlin.math.roundToInt

/**
 * One filmed minute. [count] is null if the video could not be read. [filmed] is null if a gallery film does not
 * say when it was made. The user then types the [day].
 */
data class Take(
    val video: String, val count: PulseCount?, val gallery: Boolean = false, val filmed: Instant? = null, val day: String = ""
) : Serializable {
    fun date(now: Instant = Instant.now()): LocalDate? = filmed?.indiaDate() ?: pastDay(day, now)
    val undated get() = gallery && date() == null
}

/** The voltage, and whatever was left on, can change from one day to the next. */
fun differentDays(entry: TestEntry): Boolean {
    val (off, load) = listOf(entry.off ?: return false, entry.load ?: return false)
    // Only gallery films are checked, so a test filmed here just before midnight still counts.
    return (off.gallery || load.gallery) && off.date()?.let { day -> load.date()?.let { it != day } } == true
}

/** When the test was filmed, which for gallery films is not when it is saved. */
fun testTime(entry: TestEntry, now: Instant = Instant.now()): Instant {
    val last = entry.load ?: entry.off
    if (last?.gallery != true) return now
    return last.filmed ?: last.date(now)?.let { onDay(it, now) } ?: now
}

data class Place(val latitude: Double, val longitude: Double, val metres: Int) : Serializable

/** Everything the user entered or filmed. Text stays as typed, so a half-finished value is not lost. */
data class TestEntry(
    val serial: String? = null,
    val pulses: String = "",
    /** True if the main switch was off, false if appliances were switched off one by one. */
    val mainSwitch: Boolean? = null,
    val off: Take? = null,
    val watts: String = "",
    val volts: String = "",
    val supply: String = "",
    val label: String? = null,
    val read: ApplianceLabel? = null,
    val load: Take? = null
) : Serializable {
    val impPerKwh get() = parsePulseRate(pulses)
    val power get() = parsePower(watts)
    val wattsWrong get() = watts.isNotBlank() && power == null
    val voltsWrong get() = volts.isNotBlank() && parseVolts(volts) == null
    val supplyWrong get() = supply.isNotBlank() && parseSupply(supply) == null
    val ready get() = impPerKwh != null && power != null && !voltsWrong && !supplyWrong
}

enum class Off { QUIET, BLINKING, SHAKY, TOO_SHORT, UNREADABLE }

enum class Load { GOOD, UNSURE, NO_BLINKS, TOO_SHORT, UNREADABLE }

enum class Verdict { NORMAL, SLIGHTLY_HIGH, SLIGHTLY_LOW, HIGH, LOW }

/**
 * [low] to [high] is what an honest meter could show for this appliance. [catches] is how many percent fast
 * a meter must run before this test would notice.
 */
data class LoadResult(val metered: Int, val low: Int, val high: Int, val catches: Int, val verdict: Verdict)

private const val OFF_SECONDS = 50
private const val LOAD_SECONDS = 20
private const val WATT_SECONDS_PER_KWH = 3_600_000.0

// Heating appliances may use 10% less or 5% more than their label (IEC 60335-1).
private const val APPLIANCE_LOW = 0.90
private const val APPLIANCE_HIGH = 1.05

/** Class 1 meters are within 1% when new. This leaves room for temperature and age. */
private const val METER_ERROR = 0.025

/** The voltage moves a little between reading it and filming. */
private const val SUPPLY_ERROR = 0.015
private const val USUAL_SUPPLY = 230.0
private val ANY_SUPPLY = 207.0..253.0
private val USUAL_RATING = 220..240

/** Two frames, at the slowest usual rate of 30 a second. */
private const val TIMING_ERROR_SECONDS = 2 / 30.0

/** Just outside the range may be chance. Further out than this is worth acting on. */
private const val CLEARLY = 0.10

fun checkOff(count: PulseCount?): Off = when {
    count == null -> Off.UNREADABLE
    count.seconds < OFF_SECONDS -> Off.TOO_SHORT
    count.timing == Timing.SHAKY -> Off.SHAKY
    count.timing == Timing.UNSURE -> Off.UNREADABLE
    // The minute can start just before a blink that was due anyway, so one alone means nothing.
    count.pulses <= 1 -> Off.QUIET
    count.timing == Timing.STEADY -> Off.BLINKING
    else -> Off.UNREADABLE
}

/** The most power that could have been flowing, as the next blink may have been about to come. */
fun mostPower(count: PulseCount, impPerKwh: Int): Double =
    (count.pulses + 1) * WATT_SECONDS_PER_KWH / (impPerKwh * count.seconds)

fun checkLoad(count: PulseCount?): Load = when {
    count == null -> Load.UNREADABLE
    count.timing == Timing.NONE -> Load.NO_BLINKS
    count.seconds < LOAD_SECONDS -> Load.TOO_SHORT
    count.timing == Timing.UNSURE || count.timing == Timing.SHAKY || count.secondsPerPulse == null -> Load.UNSURE
    else -> Load.GOOD
}

/** Null until there is enough to judge. */
fun judge(entry: TestEntry): LoadResult? {
    val imp = entry.impPerKwh ?: return null
    val watts = entry.power ?: return null
    if (!entry.ready) return null
    val off = entry.off?.count ?: return null
    if (checkOff(off) !in setOf(Off.QUIET, Off.BLINKING)) return null
    val count = entry.load?.count ?: return null
    if (checkLoad(count) != Load.GOOD) return null
    val spacing = count.secondsPerPulse ?: return null

    val volts = parseVolts(entry.volts) ?: USUAL_RATING
    // A label such as "220-240 V 1850-2200 W" pairs the ends of its two ranges.
    val ratings = if (watts.first != watts.last && volts.first != volts.last) {
        listOf(watts.first to volts.first, watts.last to volts.last)
    } else {
        listOf(watts.first, watts.last).flatMap { w -> listOf(w to volts.first, w to volts.last) }
    }
    // A heating element is a plain resistance, so its power follows the square of the voltage.
    fun at(supply: Double) = ratings.map { (w, v) -> w * (supply / v) * (supply / v) }
    val known = parseSupply(entry.supply)
    val supply = known?.let { it * (1 - SUPPLY_ERROR)..it * (1 + SUPPLY_ERROR) } ?: ANY_SUPPLY

    val timing = TIMING_ERROR_SECONDS / (spacing * (count.pulses - 1))
    val low = at(supply.start).min() * APPLIANCE_LOW * (1 - METER_ERROR) * (1 - timing)
    // Whatever was still on in the first film may have been on in this one too.
    val high = at(supply.endInclusive).max() * APPLIANCE_HIGH * (1 + METER_ERROR) * (1 + timing) + mostPower(off, imp)
    val metered = WATT_SECONDS_PER_KWH / (imp * spacing)
    return LoadResult(
        metered.roundToInt(), low.roundToInt(), high.roundToInt(),
        ((high / at(known ?: USUAL_SUPPLY).average() - 1) * 100).roundToInt(),
        when {
            metered > high * (1 + CLEARLY) -> Verdict.HIGH
            metered > high -> Verdict.SLIGHTLY_HIGH
            metered < low * (1 - CLEARLY) -> Verdict.LOW
            metered < low -> Verdict.SLIGHTLY_LOW
            else -> Verdict.NORMAL
        }
    )
}

/** Names the films and photo instead of copying them. They are saved beside this record. */
fun testRecord(entry: TestEntry, place: Place?) = Properties().apply {
    fun put(name: String, value: Any?) {
        value?.let { setProperty(name, it.toString()) }
    }
    fun name(path: String?) = path?.substringAfterLast('/')?.substringAfterLast('\\')
    fun source(film: String, take: Take?) {
        if (take?.gallery != true) return
        put("$film.from", "gallery")
        put("$film.dateFrom", if (take.filmed != null) "file" else "user")
    }
    put("method", 2) // Raise this when judge changes its results.
    put("serial", entry.serial)
    put("impPerKwh", entry.impPerKwh)
    put("off.video", name(entry.off?.video))
    put("off.mainSwitch", entry.mainSwitch)
    source("off", entry.off)
    entry.off?.count?.let { count ->
        put("off.result", checkOff(count))
        put("off.timing", count.timing.name)
        put("off.pulses", count.pulses)
        put("off.seconds", count.seconds)
    }
    val load = entry.load
    if (load != null) {
        put("load.video", name(load.video))
        put("load.label", name(entry.label))
        source("load", load)
        put("load.read.watts", entry.read?.watts?.let(::showRange))
        put("load.read.volts", entry.read?.volts?.let(::showRange))
        put("load.watts", entry.power?.let(::showRange))
        put("load.volts", parseVolts(entry.volts)?.let(::showRange))
        put("load.supplyVolts", parseSupply(entry.supply))
        load.count?.let { count ->
            put("load.pulses", count.pulses)
            put("load.seconds", count.seconds)
            put("load.secondsPerPulse", count.secondsPerPulse)
        }
        judge(entry)?.let {
            put("load.meteredWatts", it.metered)
            put("load.lowWatts", it.low)
            put("load.highWatts", it.high)
            put("load.verdict", it.verdict)
        }
    }
    place?.let {
        put("place.latitude", it.latitude)
        put("place.longitude", it.longitude)
        put("place.withinMetres", it.metres)
    }
}
