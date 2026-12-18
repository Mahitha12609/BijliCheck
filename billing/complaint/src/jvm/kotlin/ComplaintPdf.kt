package bijlicheck.billing.complaint

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Local desktop PDF adapter. browser is the installed Chromium/Chrome/Edge executable.
 * Returns finished bytes so the host controls file creation, export and sharing.
 */
object ComplaintPdf {
    fun generate(approved: Approved, browser: Path): ByteArray {
        require(Files.isRegularFile(browser))
        val dir = Files.createTempDirectory("bijli-complaint-").toFile()
        try {
            val html = dir.resolve("letter.html").apply { writeText(approved.html) }
            val pdf = dir.resolve("letter.pdf")
            val process = ProcessBuilder(browser.toAbsolutePath().toString(), "--headless", "--disable-gpu",
                "--disable-background-networking", "--disable-extensions", "--no-first-run",
                "--user-data-dir=${dir.resolve("profile")}", "--no-pdf-header-footer",
                "--print-to-pdf=${pdf.absolutePath}", html.toURI().toASCIIString())
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            try {
                check(process.waitFor(60,TimeUnit.SECONDS)) { "PDF generation timed out" }
                check(process.exitValue() == 0 && pdf.isFile) { "PDF generation failed" }
                return pdf.readBytes().also {
                    check(it.size > 5 && String(it,0,5,Charsets.US_ASCII) == "%PDF-") { "Invalid PDF output" }
                }
            } finally {
                if (process.isAlive) process.destroyForcibly().waitFor()
            }
        } finally {
            check(dir.deleteRecursively()) { "Temporary complaint files could not be fully removed" }
        }
    }
}
