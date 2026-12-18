package bijlicheck.billing.complaint

import bijlicheck.billing.xray.*
import java.time.LocalDate

/** account and sourceId stay local. caption is the public attachment description.
 * Optional PNG is a user-reviewed, redacted preview. Full original documents stay local.
 */
class EvidenceItem(val account: String, val sourceId: String, val caption: String, png: ByteArray? = null) {
    private val preview = png?.copyOf()
    fun image() = preview?.copyOf()
    init {
        require(account.isNotBlank() && sourceId.isNotBlank() && caption.isNotBlank())
        if (preview != null) require(preview.size in 24..2_000_000 &&
            preview.take(8) == listOf(137,80,78,71,13,10,26,10).map(Int::toByte))
    }
}

data class Draft(val account: String, val language: Language, val recipient: String, val subject: String,
    val body: String, val request: String, val items: List<EvidenceItem>, val displayAccount: Boolean = false) {
    init {
        require(listOf(account,recipient,subject,body,request).all { it.isNotBlank() })
        require(items.all { it.account == account } && items.distinctBy { it.sourceId }.size == items.size)
    }
    /** Call after user reviews the edited text, optional identifier and selected evidence. */
    fun approve(): Approved = Approved(ComplaintHtml.render(this))
    fun preview(): String = ComplaintHtml.render(this)
}
class Approved internal constructor(val html: String)

object ComplaintCopilot {
    fun draft(report: Report, selectedFindings: List<Finding>, evidence: List<EvidenceItem>,
              recipient: String, language: Language): Draft {
        val bill = report.bill
        require(bill.confirmed && bill.meter == report.evidence.meter && bill.sourceId.isNotBlank())
        require(selectedFindings.isNotEmpty() && selectedFindings.all { it in report.findings && it.status == Status.DIFFERENCE })
        val hi = language == Language.HINDI
        val intro = if (hi) "बिल की अवधि" else "Billing period"
        val end = bill.cycle.endExclusive.minusDays(1)
        val findings = selectedFindings.distinct().joinToString("\n") { it.explain(language) }
        return Draft(bill.meter.accountId, language, recipient,
            if (hi) "बिजली बिल की जाँच का अनुरोध" else "Request to review my electricity bill",
            "$intro: ${bill.cycle.start} – $end\n\n$findings",
            if (hi) "कृपया इन अंतरों की जाँच करें, गणना समझाएँ और त्रुटि की पुष्टि होने पर संशोधित बिल जारी करें।"
            else "Please check these differences, explain the calculation, and issue a corrected bill if an error is confirmed.",
            evidence.toList())
    }
}

/** Immutable state for the host to persist. Only recordSubmission changes submitted status.
 * A reminder is a user-selected follow-up date. Clearing or closing removes it.
 */
data class Tracking(val reference: String? = null, val submitted: LocalDate? = null,
    val reminder: LocalDate? = null, val closed: Boolean = false) {
    init {
        require((reference == null) == (submitted == null) && reference?.isBlank() != true)
        require(!closed || (reference != null && reminder == null))
        require(reminder == null || (submitted != null && reminder >= submitted && !closed))
    }
    fun recordSubmission(actualReference: String, date: LocalDate): Tracking {
        require(reference == null)
        return Tracking(actualReference.trim(),date)
    }
    fun followUp(date: LocalDate?) = copy(reminder = date)
    fun resolve() = copy(reminder = null,closed = true)
    fun due(on: LocalDate) = reminder != null && reminder <= on
}
