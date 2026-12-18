package bijlicheck.billing.complaint

import bijlicheck.billing.xray.Language
import java.util.Base64

internal object ComplaintHtml {
    private fun escape(text: String) = text.replace("&","&amp;").replace("<","&lt;")
        .replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;")

    fun render(d: Draft): String = buildString {
        val hi = d.language == Language.HINDI
        append("<!doctype html><html lang='").append(if (hi) "hi" else "en").append("'><meta charset='utf-8'>")
        append("""<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; style-src 'unsafe-inline'">""")
        append("<title>").append(escape(d.subject)).append("</title>")
        append("""<style>
            @page {size:A4;margin:18mm 17mm}
            body {font:12pt/1.55 "Nirmala UI","Noto Sans Devanagari",sans-serif;color:#162731;overflow-wrap:anywhere}
            h1 {font-size:19pt} h2 {font-size:14pt;break-after:avoid}
            p {white-space:pre-wrap;orphans:3;widows:3}
            figure {margin:10pt 0;break-inside:avoid} img {max-width:100%;max-height:160mm}
            </style><body>""")
        append("<h1>").append(escape(d.subject)).append("</h1><p>")
        append(if (hi) "सेवा में: " else "To: ").append(escape(d.recipient)).append("</p>")
        if (d.displayAccount) append("<p>").append(if (hi) "खाता: " else "Account: ").append(escape(d.account)).append("</p>")
        append("<p>").append(escape(d.body)).append("</p><p>").append(escape(d.request)).append("</p>")
        if (d.items.isNotEmpty()) {
            append("<h2>").append(if (hi) "चुने गए साक्ष्य" else "Selected evidence").append("</h2>")
            d.items.forEachIndexed { i, item ->
                append("<figure><figcaption>").append(i+1).append(". ").append(escape(item.caption))
                val bytes = item.image()
                append(if (bytes == null) (if (hi) " (अलग से संलग्न करें)" else " (attach separately)") else "")
                append("</figcaption>")
                if (bytes != null) append("<img alt='' src='data:image/png;base64,")
                    .append(Base64.getEncoder().encodeToString(bytes)).append("'>")
                append("</figure>")
            }
        }
        append("</body></html>")
    }
}
