package bijlicheck.vision.records

import bijlicheck.billing.complaint.Draft
import bijlicheck.billing.complaint.EvidenceItem
import bijlicheck.billing.xray.Check
import bijlicheck.billing.xray.Finding
import bijlicheck.billing.xray.Language
import bijlicheck.billing.xray.Status
import bijlicheck.billing.xray.title
import bijlicheck.vision.bill.BillEntry
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.BillResult
import bijlicheck.vision.bill.Line
import bijlicheck.vision.bill.Note
import bijlicheck.vision.bill.checkBill
import bijlicheck.vision.bill.showDate
import bijlicheck.vision.truth.Off
import bijlicheck.vision.truth.Verdict
import java.math.RoundingMode

/** A saved file that backs a point. [personal] files show the user's name and address. */
data class Proof(val file: String, val caption: String, val personal: Boolean = false) {
    /** Films cannot be printed, so the letter only lists them. */
    val isPhoto get() = file.endsWith(".jpg")
}

/** One thing to raise. [strong] points do not match, the others only need an explanation. */
data class Point(val text: String, val strong: Boolean, val aboutMeter: Boolean, val proofs: List<Proof>, val testSerial: String? = null)

/** Everything worth raising about [bill] and the saved meter tests, in a fixed order whatever the [language]. */
fun points(bill: SavedBill?, readings: List<MeterReading>, tests: List<SavedTest>, language: Language): List<Point> {
    val hindi = language == Language.HINDI
    fun t(en: String, hi: String) = if (hindi) hi else en
    val found = mutableListOf<Point>()
    if (bill != null) {
        val result: BillResult = checkBill(bill.entry, "${bill.id}.jpg", ownReadings(readings.filterNot { it.id.startsWith("typed-") }))
        val paper = Proof("${bill.id}.jpg", t("Electricity bill", "बिजली बिल"), personal = true)
        for ((lines, strong) in listOf(result.wrong to true, result.ask to false)) for (line in lines) {
            val (text, photo) = when (line) {
                is Line.Engine -> about(line.finding, language) to null
                is Line.Own -> about(line, language) to line.reading?.let {
                    Proof("${it.photo}.jpg", t("My meter photo of ${showDate(it.date)}", "${showDate(it.date)} की मेरे मीटर की फ़ोटो"))
                }
            }
            found.add(Point(text, strong, aboutMeter = false, listOfNotNull(photo, paper)))
        }
    }
    val standalone = tests.mapNotNull { it.serial.meterKey() }.distinct().singleOrNull()
    for (test in tests) {
        if (bill != null) {
            if (!test.belongsTo(bill.entry)) continue
        } else if (standalone == null || test.serial.meterKey() != standalone) continue
        if (test.off != Off.QUIET && test.off != Off.BLINKING) continue
        val day = showDate(test.at.indiaDate())
        val meter = t("meter", "मीटर") + test.serial?.let { " $it" }.orEmpty()
        if (test.off == Off.BLINKING && test.mainSwitch) found.add(
            Point(
                t(
                    "On $day I turned off my main switch. The test light of $meter still blinked ${test.offPulses} times in ${test.offSeconds} seconds.",
                    "$day को मैंने मेन स्विच बंद किया। फिर भी $meter की लाइट ${test.offSeconds} सेकंड में ${test.offPulses} बार टिमटिमाई।"
                ),
                strong = true, aboutMeter = true, testSerial = test.serial,
                proofs = listOfNotNull(test.offVideo?.let { Proof(it, t("Video with the main switch off, $day", "मेन स्विच बंद होने का वीडियो, $day")) })
            )
        )
        if (test.verdict == Verdict.HIGH) found.add(
            Point(
                t(
                    "On $day I ran one ${test.watts} W appliance with everything else off. By its test light, $meter counted " +
                        "${test.metered} W. Allowing for voltage and tolerance, I expected at most ${test.high} W.",
                    "$day को मैंने बाकी सब बंद करके ${test.watts} W का एक उपकरण चलाया। लाइट के हिसाब से $meter ने ${test.metered} W गिना। " +
                        "वोल्टेज और छूट जोड़कर भी ज़्यादा से ज़्यादा ${test.high} W होना चाहिए था।"
                ),
                strong = true, aboutMeter = true, testSerial = test.serial,
                proofs = listOfNotNull(
                    test.label?.let { Proof(it, t("Appliance label", "उपकरण का लेबल")) },
                    test.offVideo?.let { Proof(it, t("Video with everything off, $day", "सब कुछ बंद होने का वीडियो, $day")) },
                    test.loadVideo?.let { Proof(it, t("Video with the appliance on, $day", "उपकरण चलने का वीडियो, $day")) }
                )
            )
        )
    }
    return found
}

private fun about(finding: Finding, language: Language): String {
    fun t(en: String, hi: String) = if (language == Language.HINDI) hi else en
    if (finding.check == Check.CATEGORY) return t(
        "The bill uses the shop or other tariff, but this is a home connection.",
        "बिल में दुकान या अन्य की दर लगी है, जबकि यह घर का कनेक्शन है।"
    )
    val money = finding.check in setOf(Check.CHARGE, Check.NET, Check.BILL_SUM)
    fun show(value: String?): String {
        val number = value?.toBigDecimalOrNull() ?: return value ?: "-"
        return if (money) "₹" + number.setScale(2, RoundingMode.HALF_UP).toPlainString() else number.stripTrailingZeros().toPlainString()
    }
    val name = finding.title(language)
    val bill = show(finding.observed)
    val expected = show(finding.expected)
    return if (finding.status == Status.DIFFERENCE) {
        t("$name: the bill says $bill, but it should be $expected.", "$name: बिल में $bill है, जबकि $expected होना चाहिए।")
    } else {
        t("$name: the bill says $bill, but I estimate $expected.", "$name: बिल में $bill है, जबकि मेरा अनुमान $expected है।")
    }
}

private fun about(line: Line.Own, language: Language): String {
    fun t(en: String, hi: String) = if (language == Language.HINDI) hi else en
    val amount = line.amount?.toPlainString()
    val billed = line.billed?.toPlainString()
    val billedOn = line.billedOn?.let(::showDate)
    val mine = line.reading?.kwh?.toPlainString()
    val day = line.reading?.date?.let(::showDate)
    return when (line.note) {
        Note.ESTIMATED -> t("This bill is based on an estimated reading.", "यह बिल अनुमानित रीडिंग पर बना है।")
        Note.OLD_DUES -> t("Arrears of ₹$amount were added. Please say which bills they are from.", "₹$amount का पुराना बकाया जोड़ा गया है। कृपया बताएँ कि यह किन बिलों का है।")
        Note.LONG_PERIOD -> t("The bill covers $amount days. Please explain how the slabs were applied.", "बिल $amount दिन का है। कृपया बताएँ कि स्लैब कैसे लगाए गए।")
        else -> t(
            "The bill gives a reading of $billed on $billedOn. My photo of the meter on $day shows $mine.",
            "बिल में $billedOn की रीडिंग $billed है। $day की मेरी फ़ोटो में मीटर $mine दिखाता है।"
        )
    }
}

/** The words of a letter, for the user to edit. */
data class Words(val recipient: String, val subject: String, val body: String, val request: String)

fun write(chosen: List<Point>, bill: BillEntry?, serial: String?, language: Language): Words {
    require(chosen.isNotEmpty())
    fun t(en: String, hi: String) = if (language == Language.HINDI) hi else en
    val onBill = chosen.any { !it.aboutMeter }
    val onMeter = chosen.any { it.aboutMeter }
    val company = bill?.utility?.name
    val meter = if (bill != null) bill.text[BillField.METER]?.takeIf { bill.meterKey != null }
        else chosen.mapNotNull { it.testSerial }.distinct().singleOrNull()
    val body = buildString {
        if (meter != null) appendLine(t("Meter number: $meter", "मीटर नंबर: $meter"))
        if (onBill && bill != null) {
            val period = listOf(BillField.FROM, BillField.TO).map { showDate(bill.date(it)!!) }
            appendLine(t("Billing period: ${period[0]} to ${period[1]}", "बिल की अवधि: ${period[0]} से ${period[1]}"))
        }
        if (isNotEmpty()) appendLine()
        appendLine(t("I found the following:", "मुझे ये बातें मिलीं:"))
        chosen.forEachIndexed { n, point -> append("\n${n + 1}. ${point.text}") }
    }
    val requests = listOfNotNull(
        t(
            "Please check this bill, explain how it was worked out, and correct it if there is an error.",
            "कृपया इस बिल की जाँच करें, हिसाब समझाएँ और गलती हो तो बिल ठीक करें।"
        ).takeIf { onBill },
        t(
            "Please arrange an official test of this meter and share the result with me in writing.",
            "कृपया इस मीटर की सरकारी जाँच कराएँ और नतीजा मुझे लिखित में दें।"
        ).takeIf { onMeter }
    )
    return Words(
        t("Customer care", "ग्राहक सेवा") + if (company != null) ", $company" else t(", electricity company", ", बिजली कंपनी"),
        if (onBill) t("Please check my electricity bill", "मेरे बिजली बिल की जाँच करें")
        else t("Please test my electricity meter", "मेरे बिजली मीटर की जाँच करें"),
        body, requests.joinToString(" ")
    )
}

/** [text] is the whole letter as edited. [pictures] holds a PNG for each photo the user chose to include. */
fun draft(
    recipient: String, subject: String, text: String, name: String, consumer: String, language: Language,
    proofs: List<Proof>, pictures: Map<String, ByteArray>
): Draft {
    fun t(en: String, hi: String) = if (language == Language.HINDI) hi else en
    val account = consumer.trim().ifEmpty { "home" }
    return Draft(
        account, language, recipient.trim(), subject.trim(), text.trim(),
        t("Thank you.", "धन्यवाद।") + if (name.isBlank()) "" else "\n${name.trim()}",
        proofs.map { EvidenceItem(account, it.file, it.caption, pictures[it.file]) }, displayAccount = consumer.isNotBlank()
    )
}
