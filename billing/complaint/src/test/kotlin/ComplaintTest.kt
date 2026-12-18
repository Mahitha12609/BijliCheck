package bijlicheck.billing.complaint

import bijlicheck.billing.tariff.*
import bijlicheck.billing.xray.*
import java.time.LocalDate
import java.nio.file.*
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import java.awt.Color

fun main(args: Array<String>) {
    val z = 0.toBigDecimal()
    val one = 1.toBigDecimal()
    val start = LocalDate.parse("2026-09-01")
    val end = start.plusMonths(1)
    val meter = Meter("PRIVATE-ACCOUNT","PRIVATE-METER","import")
    val first = Reading(meter,start,1000.toBigDecimal(),"private/photo-a",true)
    val last = Reading(meter,end,1150.toBigDecimal(),"private/photo-b",true)
    val bill = Bill(meter,"MSEDCL","RESIDENTIAL",Cycle(start,end,180.toBigDecimal()),
        first.kWh,last.kWh,one,Basis.ACTUAL,emptyMap(),false,null,null,"private/bill",true)
    val evidence = Evidence(meter,one,listOf(first,last),BillAmounts(z,z,z,z,z,z))
    val report = BillXray.verify(bill,evidence,MhAccount(MhCategory.RESIDENTIAL,2.toBigDecimal(),Phase.SINGLE,
        false,Payment.POSTPAID,z))
    val finding = report.findings.single { it.check == Check.INDEPENDENT_UNITS }
    check(finding.status == Status.DIFFERENCE && finding.difference?.compareTo(30.toBigDecimal()) == 0)
    val image = BufferedImage(300,80,BufferedImage.TYPE_INT_RGB)
    image.createGraphics().apply {
        color = Color.WHITE; fillRect(0,0,300,80); color = Color.BLACK
        drawString("Synthetic meter reading: 1150 kWh",15,45); dispose()
    }
    val bytes = ByteArrayOutputStream().also { check(ImageIO.write(image,"png",it)) }.toByteArray()
    val photo = EvidenceItem(meter.accountId,last.evidenceId,"Meter reading 1150 kWh",bytes)
    val file = EvidenceItem(meter.accountId,bill.sourceId,"September electricity bill")
    val omit = EvidenceItem(meter.accountId,"local/hidden","EXCLUDED-EVIDENCE")
    for (language in Language.entries) {
        val draft = ComplaintCopilot.draft(report,listOf(finding),listOf(photo,file,omit),"Utility desk",language)
        check(listOf("180","150","2026-09-01","2026-09-30").all { it in draft.body })
        val edited = draft.copy(items=listOf(photo,file),body=draft.body + "\n" +
            (1..90).joinToString("\n") { if(language == Language.HINDI) "पंक्ति $it — मीटर रीडिंग की जाँच करें।" else "Line $it — Please review the recorded units." } +
            "\nEND-REVIEW",request="Edited request <script>example</script>")
        val approved = edited.approve()
        check(approved.html == edited.preview())
        check(listOf("PRIVATE-ACCOUNT","PRIVATE-METER","private/photo","EXCLUDED-EVIDENCE","<script>").none { it in approved.html })
        check("data:image/png" in approved.html && "&lt;script&gt;" in approved.html)
        check("PRIVATE-ACCOUNT" in edited.copy(displayAccount=true).preview())
        if (args.size == 2) {
            val dir = Files.createDirectories(Paths.get(args[1]))
            Files.write(dir.resolve(language.name + ".pdf"),ComplaintPdf.generate(approved,Paths.get(args[0])))
        }
    }
    fun rejected(block: () -> Unit) = check(runCatching(block).isFailure)
    rejected { ComplaintCopilot.draft(report,emptyList(),listOf(file),"Desk",Language.ENGLISH) }
    rejected { ComplaintCopilot.draft(report,listOf(report.findings.first { it.status == Status.REVIEW }),listOf(file),"Desk",Language.ENGLISH) }
    rejected { ComplaintCopilot.draft(report,listOf(finding),listOf(EvidenceItem("other","doc","Other")),"Desk",Language.ENGLISH) }
    val draftState = Tracking()
    check(draftState.reference == null && !draftState.due(start))
    val submitted = draftState.recordSubmission(" REF-1 ",start)
    val scheduled = submitted.followUp(start.plusDays(2))
    check(!scheduled.due(start) && scheduled.due(start.plusDays(2)))
    check(!scheduled.followUp(null).due(end) && !scheduled.resolve().due(end))
    rejected { submitted.recordSubmission("another",end) }
    rejected { draftState.followUp(start) }
    rejected { scheduled.resolve().followUp(end) }
    println("Complaint draft, privacy, bilingual preview, reference and reminder checks passed.")
}
