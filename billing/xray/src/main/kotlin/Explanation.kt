package bijlicheck.billing.xray

import bijlicheck.billing.tariff.Charge
import bijlicheck.billing.tariff.Issue

enum class Language { ENGLISH, HINDI }

/** Checks explained by a whole sentence. The others name two values to compare. */
private val sentences = setOf(Check.CONFIRM_INPUT, Check.INVALID_INPUT, Check.METER, Check.BASIS,
    Check.READING_GAP, Check.BREAKDOWN, Check.TARIFF)

/** What was checked, without the values. */
fun Finding.title(language: Language): String {
    fun t(en: String, hi: String) = if (language == Language.HINDI) hi else en
    return when (check) {
        Check.CONFIRM_INPUT -> t("Review the extracted fields before checking.", "पहले निकाली गई जानकारी जाँचें।")
        Check.INVALID_INPUT -> t("Check dates, readings and multiplier.", "तारीखें, रीडिंग और गुणक जाँचें।")
        Check.METER -> t("Check account, meter and register identity.", "खाता, मीटर और रजिस्टर की पहचान जाँचें।")
        Check.LICENSEE -> t("Electricity provider", "बिजली कंपनी")
        Check.CATEGORY -> t("Tariff category", "टैरिफ श्रेणी")
        Check.BASIS -> t("Confirm actual readings before comparing usage.", "खपत की तुलना से पहले वास्तविक रीडिंग की पुष्टि करें।")
        Check.OPENING -> t("Opening reading", "शुरुआती रीडिंग")
        Check.CLOSING -> t("Closing reading", "अंतिम रीडिंग")
        Check.MULTIPLIER -> t("Meter multiplier", "मीटर गुणक")
        Check.READING_GAP -> t("Reading decreased. Check meter replacement or reset.", "रीडिंग घटी है। मीटर बदलने या रीसेट होने की जाँच करें।")
        Check.BILLED_UNITS -> t("Units from bill readings", "बिल की रीडिंग से यूनिट")
        Check.INDEPENDENT_UNITS -> t("Units from your readings", "आपकी रीडिंग से यूनिट")
        Check.BREAKDOWN -> t("Check missing items and rounding.", "छूटी हुई मदें और राउंडिंग जाँचें।")
        Check.BILL_SUM -> t("Sum of printed charges", "बिल की मदों का जोड़")
        Check.NET -> t("Amount before rounding", "राउंडिंग से पहले राशि")
        Check.TARIFF -> when (issue) {
            Issue.NON_MONTHLY_CYCLE -> t("This period needs a separate slab calculation.", "इस अवधि के लिए स्लैब की अलग गणना चाहिए।")
            Issue.UP_START_UNCONFIRMED -> t("UP tariff start date is unconfirmed.", "यूपी की दर लागू होने की तारीख की पुष्टि बाकी है।")
            Issue.AP_RATES_UNCONFIRMED -> t("Andhra Pradesh rates are not yet confirmed with the official order.", "आंध्र प्रदेश की दरों का सरकारी आदेश से मिलान बाकी है।")
            Issue.MH_RATE_CONFLICT -> t("Published charges disagree for units 301–500.", "301–500 यूनिट की प्रकाशित दरों में अंतर है।")
            Issue.NEED_ARREARS -> t("Check previous dues against the ledger.", "पुराने बकाये का हिसाब जाँचें।")
            Issue.NEED_HISTORY -> t("Check last year's usage.", "पिछले वर्ष की खपत जाँचें।")
            Issue.NEED_TOD_DATA -> t("Confirm solar-hour units.", "सौर अवधि की यूनिट जाँचें।")
            Issue.NEED_PAYMENT_DETAILS -> t("Confirm payment details.", "भुगतान का विवरण जाँचें।")
            Issue.NEED_FUEL -> t("Confirm fuel adjustment.", "ईंधन समायोजन जाँचें।")
            Issue.NEED_TAXES -> t("Confirm taxes and duties.", "कर और शुल्क जाँचें।")
            Issue.NEED_OTHER_CHARGES -> t("Confirm other charges.", "अन्य शुल्क जाँचें।")
            Issue.NEED_CREDITS -> t("Confirm credits.", "जमा राशि जाँचें।")
            Issue.NEED_PRIOR_ROUNDING -> t("Confirm previous rounding.", "पिछली राउंडिंग जाँचें।")
            Issue.CHECK_CATEGORY -> t("Confirm tariff eligibility.", "टैरिफ की पात्रता जाँचें।")
            Issue.CHECK_DISCOUNT_COMBINATION -> t("Check combined rebates.", "संयुक्त छूट जाँचें।")
            Issue.MD_EXCEEDS_CONTRACTED -> t("Recorded MD exceeds contracted load — verify billing demand.", "रिकॉर्डेड MD अनुबंधित लोड से अधिक है — बिलिंग डिमांड की जाँच करें।")
            Issue.OUTSIDE_SCHEDULE -> t("No tariff for this period.", "इस अवधि की दरें उपलब्ध नहीं हैं।")
            Issue.UNSUPPORTED_LOAD -> t("Load outside supported range.", "इस भार के लिए दरें उपलब्ध नहीं हैं।")
            Issue.INVALID_INPUT, null -> t("Check tariff inputs.", "टैरिफ की जानकारी जाँचें।")
        }
        Check.CHARGE -> when (charge) {
            Charge.FIXED -> t("Fixed charge", "स्थिर शुल्क")
            Charge.CUSTOMER -> t("Customer charge", "ग्राहक शुल्क")
            Charge.URBAN -> t("Urban charge", "शहरी शुल्क")
            Charge.EXTRA_LOAD -> t("Additional load", "अतिरिक्त भार")
            Charge.ENERGY -> t("Energy charge", "ऊर्जा शुल्क")
            Charge.ENERGY_LESS_SUBSIDY -> t("Energy charge less government subsidy", "सरकारी सब्सिडी घटाकर ऊर्जा शुल्क")
            Charge.WHEELING -> t("Wheeling charge", "बिजली वितरण शुल्क")
            Charge.EXCESS_DEMAND -> t("Excess demand", "अधिक माँग शुल्क")
            Charge.SOLAR_REBATE -> t("Solar hours rebate", "सौर अवधि की छूट")
            Charge.PREPAID_REBATE -> t("Prepaid rebate", "प्रीपेड छूट")
            Charge.PROMPT_REBATE -> t("Prompt payment rebate", "समय पर भुगतान की छूट")
            Charge.DIGITAL_DISCOUNT -> t("Digital payment discount", "डिजिटल भुगतान की छूट")
            Charge.FUEL -> t("Fuel adjustment", "ईंधन समायोजन")
            Charge.TAXES -> t("Duties and taxes", "शुल्क और कर")
            Charge.OTHER -> t("Other charges", "अन्य शुल्क")
            Charge.ARREARS -> t("Previous dues", "पुराना बकाया")
            Charge.CREDITS -> t("Credits", "जमा राशि")
            Charge.PRIOR_ROUNDING -> t("Previous rounding", "पिछली राउंडिंग")
            Charge.ELECTRICITY_DUTY -> t("Electricity duty", "विद्युत शुल्क")
            Charge.TRUE_UP -> t("True-up", "ट्रू-अप")
            null -> t("Charge", "शुल्क")
        }
    }
}

/** User-facing verdict for a charge-line check. */
val Finding.verdict: String get() = when {
    check == Check.CHARGE && charge == Charge.TRUE_UP -> "CANNOT_VERIFY"
    status == Status.DIFFERENCE -> "FLAG"
    status == Status.MATCH -> "PASS"
    else -> "CANNOT_VERIFY"
}

/** One-line bilingual verdict with optional maths, e.g. "PASS (50×1.95 + 10×3.10 = 128.50)". */
fun Finding.verdictLine(language: Language, mathsEn: String? = null, mathsHi: String? = null): String {
    fun t(en: String, hi: String) = if (language == Language.HINDI) hi else en
    val v = when {
        check == Check.CHARGE && charge == Charge.TRUE_UP -> t("CANNOT_VERIFY", "सत्यापित नहीं")
        status == Status.DIFFERENCE -> t("FLAG", "फ्लैग")
        status == Status.MATCH -> t("PASS", "पास")
        else -> t("CANNOT_VERIFY", "सत्यापित नहीं")
    }
    val label = title(language)
    val maths = if (language == Language.HINDI) (mathsHi ?: mathsEn) else (mathsEn ?: mathsHi)
    return if (maths != null) "$v ($maths)" else "$v — $label"
}

fun Finding.explain(language: Language): String {
    fun t(en: String, hi: String) = if (language == Language.HINDI) hi else en
    val label = title(language)
    if (check in sentences) return label
    val unit = when (check) {
        Check.CHARGE, Check.NET, Check.BILL_SUM -> "₹"
        else -> ""
    }
    val printed = observed?.let { unit + it } ?: "—"
    val target = expected?.let { unit + it } ?: "—"
    val prefix = when (status) {
        Status.MATCH -> t("Matches", "मेल खाता है")
        Status.DIFFERENCE -> t("Difference", "अंतर")
        else -> t("Review", "जाँचें")
    }
    return t("$prefix — $label. Bill $printed, comparison $target.",
             "$prefix — $label। बिल $printed, तुलना $target।")
}
