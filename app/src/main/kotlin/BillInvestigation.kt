package bijlicheck.vision.records

import bijlicheck.billing.xray.Check
import bijlicheck.billing.xray.Language
import bijlicheck.billing.xray.title
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.BillResult
import bijlicheck.vision.bill.Line
import bijlicheck.vision.bill.OwnReading
import bijlicheck.vision.bill.checkBill
import bijlicheck.vision.truth.Off
import bijlicheck.vision.truth.Verdict
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class UsageChange(
    val appliance: String,
    val watts: BigDecimal,
    val previousHoursPerDay: BigDecimal,
    val currentHoursPerDay: BigDecimal,
    val days: Int
)

data class InvestigationInput(
    val current: SavedBill,
    val previous: List<SavedBill> = emptyList(),
    val readings: List<MeterReading> = emptyList(),
    val tests: List<SavedTest> = emptyList(),
    val changes: List<UsageChange> = emptyList()
)

data class BillPeriod(
    val id: String, val from: LocalDate, val to: LocalDate,
    val days: Long, val kWh: BigDecimal, val dailyKWh: BigDecimal,
    val payable: BigDecimal
)

enum class Cause {
    CONSUMPTION, LONGER_PERIOD, TARIFF_CHANGE, ARREARS, ADDITIONAL_CHARGES,
    BILL_DISCREPANCY, METER_SCREENING, HOUSEHOLD_CHANGE, INSUFFICIENT_EVIDENCE, STABLE
}
enum class Confidence { OBSERVED, POSSIBLE, UNKNOWN }
enum class NextAction {
    VERIFY_READING, CHECK_RECEIPT, CHECK_TARIFF, REPEAT_TEST,
    COMPARE_DAILY_USE, ADD_PREVIOUS_BILL, CONFIRM_METER, COMPLETE_BILL,
    REVIEW_CHARGES, MONITOR
}

data class InvestigationFinding(
    val cause: Cause, val confidence: Confidence, val evidence: String,
    val limitation: String, val action: NextAction, val sourceIds: List<String>
)

data class InvestigationResult(
    val current: BillPeriod?, val previous: BillPeriod?,
    val extraDaysKWh: BigDecimal?, val paceChangeKWh: BigDecimal?,
    val billCheck: BillResult?, val findings: List<InvestigationFinding>,
    val nextAction: NextAction
)

/** Pure snapshot analysis. Call again when the user corrects a record. */
fun investigate(input: InvestigationInput): InvestigationResult = Investigation(input).run()

private fun BigDecimal.display() = setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

private fun SavedBill.period(): BillPeriod? {
    val from = entry.date(BillField.FROM) ?: return null
    val to = entry.date(BillField.TO) ?: return null
    val days = ChronoUnit.DAYS.between(from, to)
    val units = entry.number(BillField.UNITS) ?: return null
    val payable = entry.number(BillField.PAYABLE) ?: return null
    if (days <= 0 || units.signum() < 0 || payable.signum() < 0) return null
    return BillPeriod(id, from, to, days, units, units.divide(days.toBigDecimal(), 10, RoundingMode.HALF_UP), payable)
}

internal fun investigateLocalized(input: InvestigationInput, language: Language) = Investigation(input, language).run()

private class Investigation(private val input: InvestigationInput, private val language: Language = Language.ENGLISH) {
    private fun text(en: String, hi: String) = if (language == Language.HINDI) hi else en

    private fun chargeName(field: BillField) = when (field) {
        BillField.PP_TRUE_UP -> "पीपी ट्रू-अप शुल्क"
        BillField.FIXED -> "स्थिर शुल्क"
        BillField.CUSTOMER -> "उपभोक्ता शुल्क"
        BillField.FUEL -> "ईंधन शुल्क"
        BillField.WHEELING -> "वहन शुल्क"
        BillField.CREDITS -> "समायोजन"
        BillField.TAXES -> "कर"
        else -> "अन्य शुल्क"
    }

    private val bill = input.current.entry
    private val ids = listOf(input.current.id)
    private val findings = mutableListOf<InvestigationFinding>()
    private val current = input.current.period()
    private var previous: BillPeriod? = null
    private var durationEffect: BigDecimal? = null
    private var paceEffect: BigDecimal? = null
    private var check: BillResult? = null

    private fun add(
        cause: Cause, confidence: Confidence, evidence: String, limitation: String,
        action: NextAction, sources: List<String> = ids
    ) {
        findings += InvestigationFinding(cause, confidence, evidence, limitation, action, sources.distinct())
    }

    private fun missing(reason: String, limitation: String, action: NextAction) =
        add(Cause.INSUFFICIENT_EVIDENCE, Confidence.UNKNOWN, reason, limitation, action)

    fun run(): InvestigationResult {
        if (current == null) {
            missing(text("The bill lacks a valid period, units or payable amount.", "बिल की अवधि, यूनिट या देय राशि सही नहीं है।"),
                text("Daily consumption cannot be calculated.", "रोज़ाना खपत नहीं निकाल सकते।"), NextAction.COMPLETE_BILL)
        } else {
            val prior = selectPrior(current)
            previous = prior?.period()
            checkReadings(current)
            charges(prior)
            if (prior != null) compare(current, prior)
            household(current)
            screening()
        }
        // A directly contradictory observation takes precedence over a usage hypothesis.
        val ordered = findings.sortedBy {
            when {
                it.action == NextAction.VERIFY_READING && it.cause == Cause.BILL_DISCREPANCY -> 0
                it.action == NextAction.CONFIRM_METER -> 1
                it.cause == Cause.BILL_DISCREPANCY -> 2
                it.cause == Cause.ARREARS -> 3
                it.cause == Cause.METER_SCREENING -> 4
                it.cause == Cause.CONSUMPTION -> 5
                it.cause == Cause.STABLE -> 8
                it.action == NextAction.ADD_PREVIOUS_BILL -> 6
                it.cause == Cause.INSUFFICIENT_EVIDENCE -> 7
                else -> 5
            }
        }
        return InvestigationResult(current, previous, durationEffect, paceEffect, check, ordered, ordered.first().action)
    }

    private fun selectPrior(now: BillPeriod): SavedBill? {
        val key = bill.meterKey
        if (key == null || bill.utility == null) {
            missing(text("Meter number or utility is missing.", "मीटर नंबर या बिजली कंपनी की जानकारी नहीं है।"), text("Records cannot be safely linked.", "रिकॉर्ड को भरोसे से नहीं जोड़ सकते।"), NextAction.CONFIRM_METER)
            return null
        }
        val eligible = input.previous.filter {
            it.id != now.id && it.entry.meterKey == key && it.entry.utility == bill.utility
        }.mapNotNull { saved -> saved.period()?.let { saved to it } }
            .filter { (_, period) -> period.to <= now.from }
        val latest = eligible.maxOfOrNull { it.second.to }
        val match = eligible.singleOrNull { it.second.to == latest }
        if (match == null) {
            missing(if (latest == null) text("No earlier non-overlapping bill matches this meter and utility.", "इस मीटर और कंपनी के लिए पहले की अलग अवधि का बिल नहीं मिला।")
                    else text("Multiple bills end on $latest.", "एक से अधिक बिल $latest को खत्म होते हैं।"),
                text("A change in daily use cannot be established.", "रोज़ की खपत में बदलाव तय नहीं कर सकते।"), NextAction.ADD_PREVIOUS_BILL)
        }
        return match?.first
    }

    private fun checkReadings(now: BillPeriod) {
        val readings = input.readings.filter {
            bill.meterKey != null && it.serial.meterKey() == bill.meterKey && !it.leftOut &&
                it.kwh.signum() >= 0 && it.at.indiaDate() >= (previous?.from ?: now.from)
        }.sortedBy { it.at }
        if (!bill.ready) {
            missing(text("Required bill details are incomplete or invalid.", "बिल की ज़रूरी जानकारी अधूरी या गलत है।"),
                text("Itemised checks and tariff verification are unavailable.", "हर मद और दर की जाँच नहीं कर सकते।"), NextAction.COMPLETE_BILL)
            return
        }
        compareMeterIntervals(readings, now)
        // A later photo can contradict a billed closing value, but cannot establish it.
        val byDay = readings.groupBy { it.at.indiaDate() }
        val ambiguous = byDay.filterValues { samples -> samples.map { it.kwh.stripTrailingZeros() }.distinct().size > 1 }
        if (now.from in ambiguous || now.to in ambiguous) {
            missing(text("Different readings share a billing boundary date.", "बिल की शुरुआत या अंत की तारीख पर अलग-अलग रीडिंग हैं।"),
                text("Select the observation taken closest to the utility reading.", "कंपनी की रीडिंग के समय के सबसे नज़दीक की रीडिंग चुनें।"), NextAction.VERIFY_READING)
        }
        val report = checkBill(bill, input.current.id + ".jpg",
            ownReadings(readings.filterNot { it.at.indiaDate() in ambiguous }))
        check = report
        if (bill.actualReading == false) {
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE, text("The bill uses an estimated reading.", "बिल में अनुमानित रीडिंग ली गई है।"),
                text("Estimated units may differ from actual use.", "असली खपत अनुमान से अलग हो सकती है।"), NextAction.VERIFY_READING)
        }
        val independent = (report.wrong + report.ask + report.right).filterIsInstance<Line.Own>()
            .filter { it.reading != null }
        for (line in independent) {
            val reading = line.reading ?: continue
            if (line in report.right) continue
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
                text("Bill: ${line.billed} on ${line.billedOn}. Meter: ${reading.kwh} on ${reading.date}.", "बिल में ${line.billedOn} को ${line.billed} और मीटर पर ${reading.date} को ${reading.kwh} यूनिट हैं।"),
                text("Confirm the register, multiplier and reading time before disputing the bill.", "शिकायत से पहले रजिस्टर, गुणक और समय जाँचें।"),
                NextAction.VERIFY_READING, ids + listOfNotNull(reading.photo?.removeSuffix(".jpg")))
        }
        if (independent.isEmpty() && bill.meterKey != null) {
            missing(text("No independent reading verifies a billed boundary.", "शुरुआत या अंत की पुष्टि के लिए आपकी रीडिंग नहीं मिली।"),
                text("A current photo cannot reconstruct an earlier reading.", "आज की फ़ोटो से पुरानी रीडिंग तय नहीं कर सकते।"), NextAction.VERIFY_READING)
        }
        val opening = bill.number(BillField.OPENING)
        val closing = bill.number(BillField.CLOSING)
        if (opening != null && closing != null && closing < opening) {
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
                text("Closing reading $closing is below opening $opening.", "अंतिम रीडिंग $closing शुरुआती रीडिंग $opening से कम है।"),
                text("Check for rollover, a changed register or replacement before comparing.", "देखें कि मीटर शून्य पर लौटा, रजिस्टर बदला या मीटर बदला गया था।"), NextAction.VERIFY_READING)
        }
        for (line in report.wrong.filterIsInstance<Line.Engine>()) {
            val finding = line.finding
            val action = when (finding.check) {
                Check.BILLED_UNITS, Check.READING_GAP -> NextAction.VERIFY_READING
                Check.CATEGORY, Check.CHARGE -> NextAction.CHECK_TARIFF
                else -> NextAction.REVIEW_CHARGES
            }
            val item = finding.title(language)
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
                text("$item: ${finding.observed} printed, ${finding.expected} from the supplied details.", "$item में ${finding.observed} छपा है। दी गई जानकारी से ${finding.expected} आता है।"),
                text("Recheck the entered values and coverage. A mismatch is not proof of overcharging.", "जानकारी और लागू नियम जाँचें। अंतर होने से ज़्यादा वसूली साबित नहीं होती।"), action)
        }
        val issues = report.unchecked.filterIsInstance<Line.Engine>().map { it.finding }
            .filter { it.check == Check.TARIFF && it.issue != null }.map { it.title(language) }.distinct()
        if (issues.isNotEmpty() || now.to != now.from.plusMonths(1)) {
            val reason = issues.joinToString(" ").ifEmpty { text("This is not a single monthly cycle.", "यह ठीक एक महीने की अवधि नहीं है।") }
            missing("${bill.utility}: $reason",
                text("Do not treat provisional or unsupported amounts as errors.", "अपुष्ट रकम को गलती न मानें।"), NextAction.CHECK_TARIFF)
        }
    }

    /** Compare raw register pace separately from billed units. Never assume a missing multiplier. */
    private fun compareMeterIntervals(readings: List<MeterReading>, now: BillPeriod) {
        val old = previous ?: return
        if (old.to != now.from) return
        val byDay = readings.groupBy { it.at.indiaDate() }
        val dates = listOf(old.from, now.from, now.to)
        val (start, middle, end) = dates.map { byDay[it]?.singleOrNull() ?: return }
        val sources = ids + listOf(old.id, start.id, middle.id, end.id)
        if (middle.kwh < start.kwh || end.kwh < middle.kwh) {
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
                text("Saved readings decrease across the periods: ${start.kwh}, ${middle.kwh}, ${end.kwh}.", "दर्ज रीडिंग घटी हैं। क्रम से ${start.kwh}, ${middle.kwh}, ${end.kwh} यूनिट।"),
                text("Check whether the meter was replaced or a digit was misread.", "जाँचें कि मीटर बदला गया या कोई अंक गलत पढ़ा गया।"), NextAction.VERIFY_READING, sources)
            return
        }
        val before = middle.kwh - start.kwh
        val after = end.kwh - middle.kwh
        val measuredRise = after * old.days.toBigDecimal() > before * now.days.toBigDecimal()
        val billedRise = now.kWh * old.days.toBigDecimal() > old.kWh * now.days.toBigDecimal()
        if (measuredRise != billedRise) {
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
                text("Meter changes of $before in ${old.days} days and $after in ${now.days} days show a different daily trend from the bills.", "मीटर पर ${old.days} दिनों में $before और ${now.days} दिनों में $after यूनिट बढ़ीं। यह रोज़ाना बदलाव बिलों से अलग है।"),
                text("Your reading time may differ from the utility reading time. Confirm both multipliers and the register.", "आपकी और कंपनी की रीडिंग का समय अलग हो सकता है। दोनों गुणक और रजिस्टर जाँचें।"),
                NextAction.VERIFY_READING, sources)
        }
    }

    private fun charges(prior: SavedBill?) {
        bill.number(BillField.ARREARS)?.takeIf { it.signum() > 0 }?.let {
            add(Cause.ARREARS, Confidence.OBSERVED, text("The bill includes ₹${it.display()} in arrears.", "बिल में ₹${it.display()} बकाया जुड़ा है।"),
                text("The bill alone cannot establish whether these dues were already paid.", "सिर्फ़ बिल से पता नहीं चलता कि बकाया पहले चुकाया गया था या नहीं।"), NextAction.CHECK_RECEIPT)
        }
        for (field in listOf(BillField.FIXED, BillField.CUSTOMER, BillField.FUEL, BillField.WHEELING,
            BillField.OTHER, BillField.PP_TRUE_UP, BillField.TAXES, BillField.CREDITS)) {
            val amount = bill.number(field) ?: continue
            val before = prior?.entry?.number(field)
            if (before == null) {
                if (field == BillField.PP_TRUE_UP && amount.signum() > 0) add(Cause.ADDITIONAL_CHARGES,
                    Confidence.OBSERVED, text("The bill includes ₹${amount.display()} in PP true-up charges.", "बिल में ₹${amount.display()} पीपी ट्रू-अप शुल्क है।"),
                    text("The rate and applicable period need confirmation.", "दर और लागू अवधि की पुष्टि ज़रूरी है।"), NextAction.REVIEW_CHARGES)
                if (field == BillField.OTHER && amount.signum() > 0) add(Cause.ADDITIONAL_CHARGES,
                    Confidence.OBSERVED, text("Other charges total ₹${amount.display()}.", "अन्य शुल्क कुल ₹${amount.display()} हैं।"),
                    text("No comparable earlier amount is available.", "तुलना के लिए पिछली राशि नहीं है।"), NextAction.REVIEW_CHARGES)
                continue
            }
            val raisesCost = if (field == BillField.CREDITS) amount < before else amount > before
            if (raisesCost) {
                add(Cause.ADDITIONAL_CHARGES, Confidence.OBSERVED,
                    text("${field.name.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }} changed from ₹${before.display()} to ₹${amount.display()}.", "${chargeName(field)} ₹${before.display()} से बदलकर ₹${amount.display()} हुआ।"),
                    text("A changed line item may reflect units, billing days or eligibility.", "बदलाव की वजह यूनिट, बिल के दिन या पात्रता हो सकती है।"), NextAction.REVIEW_CHARGES,
                    ids + prior.id)
            }
        }
    }

    private fun compare(now: BillPeriod, prior: SavedBill) {
        val old = requireNotNull(previous)
        val sources = ids + old.id
        val days = now.days - old.days
        val extra = (old.kWh * days.toBigDecimal()).divide(old.days.toBigDecimal(), 10, RoundingMode.HALF_UP)
        val pace = now.kWh - old.kWh - extra
        durationEffect = extra
        paceEffect = pace
        val limitation = if (bill.actualReading == true && prior.entry.actualReading == true)
            text("Billed units do not identify which appliance used the power.", "बिल की यूनिट से पता नहीं चलता कि किस उपकरण ने कितनी बिजली ली।")
        else text("These are billed units. At least one reading is estimated or unconfirmed.", "ये बिल की यूनिट हैं। कम से कम एक रीडिंग अनुमानित या अपुष्ट है।")
        val faster = now.kWh * old.days.toBigDecimal() > old.kWh * now.days.toBigDecimal()
        if (faster) add(Cause.CONSUMPTION, Confidence.OBSERVED,
            text("Billed use rose from ${old.dailyKWh.display()} to ${now.dailyKWh.display()} kWh/day, about ${pace.display()} extra kWh over ${now.days} days.", "रोज़ की खपत ${old.dailyKWh.display()} से ${now.dailyKWh.display()} यूनिट हुई। ${now.days} दिनों में करीब ${pace.display()} अतिरिक्त यूनिट।"),
            limitation, NextAction.COMPARE_DAILY_USE, sources)
        if (days > 0) add(Cause.LONGER_PERIOD, Confidence.OBSERVED,
            text("${now.days} days versus ${old.days}. At the earlier pace, $days extra days account for about ${extra.display()} kWh.", "पहले ${old.days} दिन थे, अब ${now.days} हैं। पुरानी रोज़ाना खपत पर $days अतिरिक्त दिनों में करीब ${extra.display()} यूनिट बनती हैं।"),
            text("This assumes unchanged daily use.", "इस हिसाब में रोज़ की खपत समान मानी गई है।"), NextAction.REVIEW_CHARGES, sources)
        if (!faster && days <= 0) add(Cause.STABLE, Confidence.OBSERVED,
            text("Daily billed use did not rise (${old.dailyKWh.display()} → ${now.dailyKWh.display()} kWh/day).", "बिल में रोज़ की खपत नहीं बढ़ी (${old.dailyKWh.display()} से ${now.dailyKWh.display()} यूनिट)।"),
            limitation, NextAction.MONITOR, sources)

        val earlier = prior.entry
        val previousEnd = earlier.number(BillField.CLOSING)
        val currentStart = bill.number(BillField.OPENING)
        if (old.to == now.from && previousEnd != null && currentStart != null && previousEnd.compareTo(currentStart) != 0) {
            add(Cause.BILL_DISCREPANCY, Confidence.POSSIBLE,
                text("The preceding bill closes at $previousEnd but this one opens at $currentStart on ${now.from}.", "पिछले बिल की अंतिम रीडिंग $previousEnd है। इस बिल में ${now.from} को पहली रीडिंग $currentStart है।"),
                text("Check estimates, corrections and meter replacements before disputing the reading.", "शिकायत से पहले अनुमान, सुधार और मीटर बदलने की जानकारी जाँचें।"),
                NextAction.VERIFY_READING, sources)
        }
        if (bill.supply != null && earlier.supply != null && bill.supply != earlier.supply) {
            add(Cause.TARIFF_CHANGE, Confidence.POSSIBLE,
                text("Supply category changed from ${earlier.supply} to ${bill.supply}.", "दोनों बिलों में बिजली कनेक्शन की श्रेणी अलग है।"),
                text("Confirm the category and applicable order with the utility.", "कंपनी से श्रेणी और लागू आदेश की पुष्टि करें।"), NextAction.CHECK_TARIFF, sources)
        } else {
            val before = earlier.number(BillField.ENERGY)
            val after = bill.number(BillField.ENERGY)
            if (before != null && after != null && old.kWh.signum() > 0 && now.kWh.signum() > 0 &&
                after * old.kWh > before * now.kWh) {
                add(Cause.TARIFF_CHANGE, Confidence.POSSIBLE,
                    text("Printed energy charges rose from ₹${before.display()} for ${old.kWh} kWh to ₹${after.display()} for ${now.kWh} kWh at a higher average price.", "पहले ${old.kWh} यूनिट के ₹${before.display()} थे, अब ${now.kWh} यूनिट के ₹${after.display()} हैं। औसत दर बढ़ी है।"),
                    text("Slabs, subsidies and different periods can change the average without a tariff revision.", "स्लैब, सब्सिडी या अवधि से भी औसत बदल सकता है।"),
                    NextAction.CHECK_TARIFF, sources)
            }
        }
        if (now.payable > old.payable && !faster && days <= 0) {
            add(Cause.ADDITIONAL_CHARGES, Confidence.POSSIBLE,
                text("Payable rose from ₹${old.payable.display()} to ₹${now.payable.display()} without higher daily use.", "रोज़ की खपत बढ़े बिना देय राशि ₹${old.payable.display()} से बढ़कर ₹${now.payable.display()} हुई।"),
                text("Compare charges, credits and rates before assigning the increase.", "पहले शुल्क, छूट और दरों की तुलना करें।"), NextAction.REVIEW_CHARGES, sources)
        }
    }

    private fun household(now: BillPeriod) {
        for (change in input.changes) {
            val (name, watts, before, after, days) = change
            val hours = BigDecimal.ZERO..24.toBigDecimal()
            if (name.isBlank() || watts.signum() <= 0 || before !in hours || after !in hours ||
                days <= 0 || days > now.days) {
                missing(text("An appliance change has invalid hours, days, name or wattage.", "उपकरण का नाम, घंटे, दिन या वॉट सही नहीं हैं।"),
                    text("No estimate was made for that change.", "इस बदलाव का अनुमान नहीं लगाया गया।"), NextAction.COMPLETE_BILL)
                continue
            }
            if (before.compareTo(after) == 0) continue
            val delta = watts.movePointLeft(3) * (after - before) * days.toBigDecimal()
            add(Cause.HOUSEHOLD_CHANGE, Confidence.POSSIBLE,
                text("$name: $watts W, $before → $after hours/day for $days days, estimated change ${delta.display()} kWh.", "$name, $watts वॉट। रोज़ $before से $after घंटे, $days दिनों में अनुमानित बदलाव ${delta.display()} यूनिट।"),
                text("Reported runtime at rated power may overstate actual draw. Do not add this to the measured change.", "लेबल की क्षमता से निकला अनुमान ज़्यादा हो सकता है। इसे मापे हुए बदलाव में दोबारा न जोड़ें।"),
                NextAction.COMPARE_DAILY_USE)
        }
    }

    private fun screening() {
        for (test in input.tests.filter { it.belongsTo(bill) }) {
            val sources = ids + test.id
            if (test.off != Off.QUIET && test.off != Off.BLINKING) {
                add(Cause.INSUFFICIENT_EVIDENCE, Confidence.UNKNOWN,
                    text("The baseline on ${test.at.indiaDate()} was inconclusive.", "${test.at.indiaDate()} की शुरुआती जाँच का नतीजा साफ़ नहीं है।"),
                    text("This test cannot establish a meter fault.", "इससे मीटर में खराबी साबित नहीं होती।"), NextAction.REPEAT_TEST, sources)
            } else if (test.verdict in setOf(Verdict.HIGH, Verdict.SLIGHTLY_HIGH) ||
                (test.off == Off.BLINKING && test.mainSwitch)) {
                val observation = if (test.off == Off.BLINKING && test.mainSwitch) text("activity with main switch reported off", "मुख्य स्विच बंद बताया गया, फिर भी बत्ती चमकी")
                    else text("above-range appliance load", "उपकरण चलाने पर अनुमान से ज़्यादा लोड दिखा")
                add(Cause.METER_SCREENING, Confidence.POSSIBLE, text("Screening on ${test.at.indiaDate()}: $observation.", "${test.at.indiaDate()} की जाँच में $observation।"),
                    text("Voltage, background loads and camera artefacts affect this screening. Only an official test can confirm a fault.", "वोल्टेज, अन्य उपकरण और कैमरा नतीजा बदल सकते हैं। आधिकारिक जाँच से ही खराबी की पुष्टि होगी।"),
                    NextAction.REPEAT_TEST, sources)
            }
        }
    }
}

/** Augments the result from [investigate] with tariff verification via [checkBill].
 *  Call this after [investigate] when the bill is ready for deep checking. */
fun InvestigationResult.withBillCheck(input: InvestigationInput): InvestigationResult {
    val bill = input.current.entry
    if (!bill.ready) return this

    val billCheck: BillResult = try {
        val ownReadings = input.readings
            .filter { !it.leftOut && it.serial != null && it.serial.meterKey() == bill.meterKey }
            .mapNotNull { r ->
                r.serial?.let { OwnReading(it, r.at.indiaDate(), r.kwh, r.id) }
            }
        checkBill(bill, input.current.id, ownReadings)
    } catch (_: Exception) {
        return this // checkBill failed — return base result as-is
    }

    val extraFindings = mutableListOf<InvestigationFinding>()
    val ids = listOf(input.current.id)

    for (line in billCheck.wrong) {
        if (line is Line.Engine) {
            extraFindings.add(InvestigationFinding(
                Cause.BILL_DISCREPANCY, Confidence.OBSERVED,
                "${line.finding.charge?.name ?: line.finding.check?.name ?: "Charge"} does not match: " +
                    "observed ${line.finding.observed ?: "?"}, expected ${line.finding.expected ?: "?"}.",
                "This assumes the tariff schedule is correctly applied.",
                NextAction.REVIEW_CHARGES, ids))
        }
    }
    for (line in billCheck.ask) {
        if (line is Line.Engine) {
            extraFindings.add(InvestigationFinding(
                Cause.ADDITIONAL_CHARGES, Confidence.POSSIBLE,
                "${line.finding.charge?.name ?: "Item"} needs checking.",
                "A written query to the electricity company may resolve this.",
                NextAction.CHECK_TARIFF, ids))
        }
    }

    val mergedFindings = findings + extraFindings
    return copy(
        billCheck = billCheck,
        findings = mergedFindings,
        nextAction = mergedFindings.firstOrNull()?.action ?: nextAction
    )
}

/** Builds [UsageChange] from the user's answers for the investigation engine. */
fun usageChanges(applianceName: String, moreHours: Boolean): List<UsageChange> = buildList {
    if (applianceName.isNotBlank()) {
        add(UsageChange(applianceName.trim(), BigDecimal(1000), BigDecimal.ZERO, BigDecimal(2), 30))
    }
    if (moreHours) {
        add(UsageChange("General use", BigDecimal(500), BigDecimal(4), BigDecimal(6), 30))
    }
}
