package bijlicheck.vision.records

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import bijlicheck.app.R
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.parseDate
import java.io.File
import java.time.Instant

/** Builds the complaint evidence pack. [packLines] is pure (unit-tested); the PDF and the share are thin. */
object EvidencePack {

    fun packLines(records: SavedRecords): List<String> {
        val lines = mutableListOf("BijliCheck evidence pack", "Made on " + Instant.now().indiaDate())
        val bills = records.bills()
        val tests = records.tests()
        val prepaid = records.prepaid()
        val cuts = records.cuts()
        val letters = records.letters()
        val replacements = records.replacements()
        val readings = records.readings() + records.manualReadings()
        if (bills.isEmpty() && tests.isEmpty() && prepaid.isEmpty() && cuts.isEmpty() && letters.isEmpty() &&
            replacements.isEmpty() && readings.isEmpty()
        ) {
            lines += "No saved evidence yet."
            return lines
        }
        for (b in bills.takeLast(8)) {
            val e = b.entry
            lines += "Bill: Rs ${e.text[BillField.PAYABLE].orEmpty()} for ${e.text[BillField.UNITS].orEmpty()} units, " +
                "due ${e.text[BillField.DUE].orEmpty()}"
        }
        for (t in tests.takeLast(8)) {
            val parts = mutableListOf("Meter test on ${t.at.indiaDate()}")
            t.verdict?.let { parts += "verdict $it" }
            t.off?.let { parts += "everything-off film $it" }
            t.serial?.let { parts += "meter $it" }
            lines += parts.joinToString(", ")
        }
        for (p in prepaid.takeLast(12)) {
            lines += "Prepaid ${p.kind.orEmpty()} Rs ${p.amount ?: "-"} on ${p.day ?: "?"}, balance Rs ${p.balance ?: "-"}"
        }
        for (c in cuts.takeLast(8)) {
            val whenCut = c.cutAt?.atZone(INDIA)?.toLocalDateTime()?.toString() ?: "unknown time"
            lines += "Power cut " + whenCut + " in " + c.state.orEmpty()
        }
        for (l in letters.takeLast(4)) lines += "Complaint letter: ${l.text}"
        for (r in replacements.takeLast(4)) {
            lines += "Meter replacement: old ${r.oldSerial ?: "?"} to new ${r.newSerial ?: "?"}, " +
                "old reading ${r.oldReading ?: "?"}, new ${r.newReading ?: "?"}, told: ${r.informed ?: "?"}"
        }
        for (w in readings.takeLast(8)) lines += "Reading ${w.serial ?: ""} ${w.kwh} kWh on ${w.at.indiaDate()}"
        return lines.filter { it.isNotBlank() }
    }

    /** Renders the pack as a PDF into the app's cache dir and returns it for sharing. */
    fun render(context: Context, lines: List<String>): File {
        val file = File(context.cacheDir, "bijlicheck-evidence.pdf")
        val pdf = PdfDocument()
        val paint = Paint().apply { textSize = 20f; color = Color.BLACK }
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        var y = 50
        fun line(text: String) {
            if (y > 790) {
                pdf.finishPage(page)
                page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
                y = 50
            }
            page.canvas.drawText(text, 40f, y.toFloat(), paint)
            y += 26
        }
        for (text in lines) {
            var rest = text
            while (rest.isNotEmpty()) {
                var count = paint.breakText(rest, true, 515f, null)
                if (count == 0) count = rest.length
                line(rest.take(count))
                rest = rest.drop(count)
            }
        }
        pdf.finishPage(page)
        pdf.writeTo(file.outputStream())
        pdf.close()
        return file
    }

    /** Shares the PDF with any app the user picks. */
    fun share(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".evidence", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_pack)))
    }
}

/** A reminder that fires in seven days; "Remind me in 7 days" in the complaint ladder. */
object Reminder {
    private const val CHANNEL = "reminders"

    fun schedule(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, ReminderReceiver::class.java)
        val pending = PendingIntent.getBroadcast(context, 7, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 7 * 24 * 60 * 60 * 1000L, pending)
    }

    /** A nudge on the next expected reading day (bill date + 30 days) to photograph the meter. */
    fun scheduleReadingDay(context: Context, billTo: String?) {
        // Bills carry dd-mm-yyyy dates, so reuse the app's date reader rather than ISO.
        val day = billTo?.let(::parseDate) ?: Instant.now().indiaDate()
        val at = day.plusDays(30).atStartOfDay(INDIA).plusHours(9).toInstant().toEpochMilli()
        if (at <= System.currentTimeMillis()) return
        val manager = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, ReminderReceiver::class.java).putExtra("readingDay", true)
        val pending = PendingIntent.getBroadcast(context, 8, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    fun notify(context: Context, readingDay: Boolean = false) {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, context.getString(R.string.reminders_channel), NotificationManager.IMPORTANCE_DEFAULT)
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(context.getString(if (readingDay) R.string.reminder_title_reading else R.string.reminder_title))
            .setContentText(context.getString(if (readingDay) R.string.reminder_note_reading else R.string.reminder_note))
            .setAutoCancel(true)
            .build()
        if (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            context.getSystemService(NotificationManager::class.java).notify(if (readingDay) 8 else 7, notification)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        Reminder.notify(context, intent.getBooleanExtra("readingDay", false))
}
