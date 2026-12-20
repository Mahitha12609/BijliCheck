package bijlicheck.vision.bill

import bijlicheck.vision.records.meterKey
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class MeterVerdict { WRONG, ASK, AGREE, NONE }

/**
 * What the freshest own meter photo says about a bill.
 * WRONG is reserved for what cannot be explained: a today-reading below the billed present
 * reading, or a photo on the reading day that does not match. A high billed daily average is
 * only ever ASK (rates, season and estimates can explain it).
 */
data class MeterCheck(
    val verdict: MeterVerdict,
    val shown: String, // the own reading shown in plain words
    val billed: String,
    val readingDay: LocalDate?,
    val billedDaily: BigDecimal?,
    val actualDaily: BigDecimal?,
    val exact: Boolean
) {
    companion object {
        fun none() = MeterCheck(MeterVerdict.NONE, "", "", null, null, null, false)
    }
}

object MeterVsBill {

    fun check(entry: BillEntry, own: List<OwnReading>, today: LocalDate): MeterCheck {
        val key = entry.text[BillField.METER]?.meterKey()
        // With no meter number on the bill, the household's own readings stand in.
        val matching = if (key == null) own else own.filter { it.serial.meterKey() == key }
        val from = entry.date(BillField.FROM)
        val to = entry.date(BillField.TO)
        val closing = entry.number(BillField.CLOSING)
        val units = entry.number(BillField.UNITS)
        val days = billDays(entry)
        val billedDaily = if (days != null && days > 0 && units != null)
            units.divide(days.toBigDecimal(), 2, RoundingMode.HALF_UP) else null
        // Only photos from inside or after this billing period can speak about it.
        val usable = matching.filter { from == null || it.date >= from }.filter { it.date <= today }
        val latest = usable.maxByOrNull { it.date }
        if (latest == null) return MeterCheck.none()
        val shown = latest.kwh.stripTrailingZeros().toPlainString()
        val billed = closing?.stripTrailingZeros()?.toPlainString().orEmpty()

        // A photo on the reading day (plus or minus one day) must match the bill exactly.
        if (to != null && closing != null && latest.date >= to.minusDays(1) && latest.date <= to.plusDays(1)) {
            val exact = latest.kwh.compareTo(closing) == 0
            return MeterCheck(if (exact) MeterVerdict.AGREE else MeterVerdict.WRONG, shown, billed,
                latest.date, billedDaily, null, exact = exact)
        }

        // A reading from before the bill end cannot be "today's reading", so it proves nothing.
        if (closing != null && to != null && latest.date >= to && latest.kwh < closing) {
            // Today's reading is below where the bill ends: it counted units not used yet.
            return MeterCheck(MeterVerdict.WRONG, shown, billed, latest.date, billedDaily, null, exact = false)
        }

        // Use since the bill against the billed daily average.
        val since = if (to == null) 0 else ChronoUnit.DAYS.between(to, latest.date)
        if (since >= 2 && closing != null) {
            val actual = latest.kwh.subtract(closing)
                .divide(BigDecimal.valueOf(since), 2, RoundingMode.HALF_UP)
            if (billedDaily != null && actual.signum() >= 0 &&
                billedDaily.compareTo(actual.multiply(BigDecimal("1.5"))) > 0
            ) {
                return MeterCheck(MeterVerdict.ASK, shown, billed, latest.date, billedDaily, actual, exact = false)
            }
        }
        return MeterCheck(MeterVerdict.AGREE, shown, billed, latest.date, billedDaily,
            if (since >= 2 && closing != null) latest.kwh.subtract(closing)
                .divide(BigDecimal.valueOf(since), 2, RoundingMode.HALF_UP) else null, exact = false)
    }

    private fun billDays(entry: BillEntry): Long? {
        val from = entry.date(BillField.FROM) ?: return null
        val to = entry.date(BillField.TO) ?: return null
        return ChronoUnit.DAYS.between(from, to).takeIf { it >= 0 }
    }
}
