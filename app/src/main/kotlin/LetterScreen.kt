package bijlicheck.vision.camera

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.print.PrintManager
import android.provider.CalendarContract
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import bijlicheck.app.BlockButton
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.Rule
import bijlicheck.app.TextButton
import bijlicheck.billing.xray.Language
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.showDate
import bijlicheck.vision.records.INDIA
import bijlicheck.vision.records.Point
import bijlicheck.vision.records.Proof
import bijlicheck.vision.records.SavedBill
import bijlicheck.vision.records.SavedLetter
import bijlicheck.vision.records.SavedRecords
import bijlicheck.vision.records.draft
import bijlicheck.vision.records.indiaDate
import bijlicheck.vision.records.points
import bijlicheck.vision.records.write
import bijlicheck.vision.text.openPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.Serializable
import java.time.Instant
import java.time.LocalDate

private const val PICTURE_SIDE = 900
private const val PICTURE_BYTES = 1_900_000
private const val BILLS_OFFERED = 3

/** What the user has put in so far. [points] and [left] hold places and file names, so changing language keeps them. */
data class LetterEntry(
    val hindi: Boolean,
    val bill: String?,
    val points: Set<Int>? = null,
    val recipient: String = "",
    val subject: String = "",
    val text: String = "",
    val name: String = "",
    val consumer: String = "",
    /** Photos and films the user took out, or put in where they start left out. */
    val changed: Set<String> = emptySet(),
    /** What [text] was written from. Going back without changing anything must not undo the user's edits. */
    val writtenFor: String? = null
) : Serializable {
    val language get() = if (hindi) Language.HINDI else Language.ENGLISH
    fun includes(proof: Proof) = (proof.file in changed) == proof.personal
    val ready get() = recipient.isNotBlank() && subject.isNotBlank() && text.isNotBlank()
}

private enum class Stage { CHOOSE, EDIT, PREVIEW, STATUS, VIEW }

/** Writes a new letter, or shows the saved one called [id]. */
@Composable
internal fun Letters(records: SavedRecords, all: Saved, id: String?, onChanged: () -> Unit, say: (Int) -> Unit, onClose: () -> Unit) {
    val hindi = LocalConfiguration.current.locales[0].language == "hi"
    var open by rememberSaveable { mutableStateOf(id) }
    var stage by rememberSaveable { mutableStateOf(if (id == null) Stage.CHOOSE else Stage.STATUS) }
    var entry by rememberSaveable { mutableStateOf(LetterEntry(hindi, all.bills.firstOrNull()?.id)) }
    val bill = all.bills.find { it.id == entry.bill }
    val found = remember(all, entry.bill, entry.hindi) { points(bill, all.readings, all.tests, entry.language) }
    val ticked = entry.points ?: found.indices.filter { found[it].strong }.toSet()
    val chosen = found.filterIndexed { n, _ -> n in ticked }
    val proofs = chosen.flatMap { it.proofs }.distinctBy { it.file }.filter { records.file(it.file).exists() }

    fun back() {
        stage = when (stage) {
            Stage.CHOOSE, Stage.STATUS -> return onClose()
            Stage.EDIT -> Stage.CHOOSE
            Stage.PREVIEW -> Stage.EDIT
            Stage.VIEW -> Stage.STATUS
        }
    }
    BackHandler(onBack = ::back)

    when (stage) {
        Stage.CHOOSE -> ChoosePoints(entry, all.bills.take(BILLS_OFFERED), found, ticked, { entry = it }, ::back) {
            val source = "${entry.bill} ${entry.hindi} ${ticked.sorted()}"
            if (entry.writtenFor != source) {
                val words = write(chosen, bill?.entry, all.readings.lastOrNull { it.serial != null }?.serial, entry.language)
                entry = entry.copy(
                    recipient = words.recipient, subject = words.subject, text = words.body + "\n\n" + words.request, writtenFor = source
                )
            }
            stage = Stage.EDIT
        }

        Stage.EDIT -> EditLetter(entry, proofs, { entry = it }, ::back) { stage = Stage.PREVIEW }

        Stage.PREVIEW -> {
            var html by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(Unit) {
                val included = proofs.filter(entry::includes)
                val pictures = withContext(Dispatchers.Default) {
                    included.filter { it.isPhoto }.mapNotNull { proof -> picture(records.file(proof.file))?.let { proof.file to it } }.toMap()
                }
                html = draft(
                    entry.recipient, entry.subject, entry.text, entry.name, entry.consumer, entry.language, included, pictures
                ).approve().html
            }
            LetterPage(html, stringResource(R.string.save_letter), ::back) {
                val page = html ?: return@LetterPage
                try {
                    val saved = records.keepLetter(entry.subject.trim(), plain(entry), page)
                    open = saved.id
                    stage = Stage.STATUS
                    say(R.string.saved)
                    onChanged()
                } catch (_: IOException) {
                    say(R.string.error_capture)
                }
            }
        }

        Stage.STATUS -> {
            // Just after saving, the list may still be loading.
            val letter = all.letters.find { it.id == open } ?: return Page({}) {}
            LetterStatus(letter, { stage = Stage.VIEW }, ::back) { changed ->
                try {
                    records.update(changed)
                    onChanged()
                } catch (_: IOException) {
                    say(R.string.error_capture)
                }
            }
        }

        Stage.VIEW -> {
            var html by remember { mutableStateOf<String?>(null) }
            val letter = open
            LaunchedEffect(letter) {
                html = try {
                    letter?.let { withContext(Dispatchers.IO) { records.letterPage(it) } }
                } catch (_: IOException) {
                    say(R.string.letter_missing)
                    null
                }
            }
            LetterPage(html, null, ::back) {}
        }
    }
}

/** The letter without pictures, for sending as a message. */
private fun plain(entry: LetterEntry) = buildString {
    if (entry.consumer.isNotBlank()) append(if (entry.hindi) "खाता: " else "Account: ").append(entry.consumer.trim()).append("\n\n")
    append(entry.text.trim()).append("\n\n").append(if (entry.hindi) "धन्यवाद।" else "Thank you.")
    if (entry.name.isNotBlank()) append("\n").append(entry.name.trim())
}

/** Small enough for a letter, as PNG. Null if the photo cannot be read. */
internal suspend fun picture(photo: File): ByteArray? = try {
    val full = openPhoto(photo)
    generateSequence(minOf(1.0, PICTURE_SIDE.toDouble() / maxOf(full.width, full.height))) { it * 0.8 }.map { scale ->
        val small = Bitmap.createScaledBitmap(full, (full.width * scale).toInt(), (full.height * scale).toInt(), true)
        ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }.first { it.size <= PICTURE_BYTES }
} catch (_: IOException) {
    null
}

@Composable
private fun Tick(text: String, on: Boolean, onChange: (Boolean) -> Unit, note: String? = null) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 13.dp),
        Arrangement.spacedBy(14.dp)
    ) {
        Box(Modifier.padding(top = 2.dp).size(20.dp).border(2.dp, Look.Ink).padding(5.dp).background(if (on) Look.Ink else Color.Transparent))
        Column(Modifier.weight(1f)) {
            BasicText(text, style = Look.Body)
            if (note != null) BasicText(note, style = Look.Note)
        }
    }
    Rule()
}

@Composable
internal fun ChoosePoints(
    entry: LetterEntry, bills: List<SavedBill>, found: List<Point>, ticked: Set<Int>,
    onChange: (LetterEntry) -> Unit, onBack: () -> Unit, onNext: () -> Unit
) {
    Page({ Actions(stringResource(R.string.write_letter), ticked.isNotEmpty(), onBack, stringResource(R.string.back), onNext) }) {
        BasicText(stringResource(R.string.letter_title), style = Look.Title)
        BasicText(
            stringResource(if (found.isEmpty()) R.string.points_none else R.string.points_note),
            Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body
        )
        Rule()
        if (bills.size > 1) {
            Choice(R.string.which_bill, bills.map { it.id to it.entry.text[BillField.TO].orEmpty() }, entry.bill, false) {
                onChange(entry.copy(bill = it, points = null))
            }
        }
        if (found.isEmpty()) return@Page
        Choice(R.string.letter_language, listOf(false to "English", true to "हिन्दी"), entry.hindi, false) { onChange(entry.copy(hindi = it)) }
        found.forEachIndexed { n, point ->
            Tick(point.text, n in ticked, { on -> onChange(entry.copy(points = if (on) ticked + n else ticked - n)) })
        }
    }
}

@Composable
internal fun EditLetter(
    entry: LetterEntry, proofs: List<Proof>, onChange: (LetterEntry) -> Unit, onBack: () -> Unit, onNext: () -> Unit
) {
    Page({ Actions(stringResource(R.string.see_letter), entry.ready, onBack, stringResource(R.string.back), onNext) }) {
        BasicText(stringResource(R.string.edit_title), style = Look.Title)
        BasicText(stringResource(R.string.edit_note), Modifier.padding(top = 4.dp, bottom = 8.dp), Look.Body)
        Writing(R.string.letter_to, entry.recipient) { onChange(entry.copy(recipient = it)) }
        Writing(R.string.letter_subject, entry.subject) { onChange(entry.copy(subject = it)) }
        Writing(R.string.letter_text, entry.text) { onChange(entry.copy(text = it)) }
        Writing(R.string.letter_consumer, entry.consumer) { onChange(entry.copy(consumer = it)) }
        Writing(R.string.letter_name, entry.name) { onChange(entry.copy(name = it)) }
        if (proofs.isEmpty()) return@Page
        Heading(R.string.proofs_heading)
        for (proof in proofs) {
            Tick(
                proof.caption, entry.includes(proof),
                { onChange(entry.copy(changed = if (proof.file in entry.changed) entry.changed - proof.file else entry.changed + proof.file)) },
                when {
                    proof.personal -> stringResource(R.string.proof_personal)
                    !proof.isPhoto -> stringResource(R.string.proof_film)
                    else -> null
                }
            )
        }
    }
}

@Composable
private fun Writing(name: Int, value: String, onChange: (String) -> Unit) {
    val label = stringResource(name)
    BasicText(label, Modifier.padding(top = 14.dp, bottom = 6.dp), Look.Note)
    BasicTextField(
        value, onChange,
        Modifier.fillMaxWidth().border(1.dp, Look.Faded).padding(12.dp).semantics { contentDescription = label },
        textStyle = Look.Body, cursorBrush = SolidColor(Look.Ink)
    )
}

/** [save] is null for a letter that is already saved. It can then be printed. */
@Composable
internal fun LetterPage(html: String?, save: String?, onBack: () -> Unit, onSave: () -> Unit) {
    val activity = LocalActivity.current
    var web by remember { mutableStateOf<WebView?>(null) }
    Column(Modifier.fillMaxSize().background(Look.Casing).safeDrawingPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth().background(Color.White)) {
            if (html == null) {
                BasicText(stringResource(R.string.letter_making), Modifier.padding(20.dp), Look.Body)
            } else {
                AndroidView(
                    factory = { context ->
                        WebView(context).apply {
                            settings.allowFileAccess = false
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                            web = this
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { it.destroy() }
                )
            }
        }
        Rule()
        Actions(save ?: stringResource(R.string.print_letter), html != null, onBack, stringResource(R.string.back)) {
            if (save != null) onSave() else activity?.let { printLetter(it, web) }
        }
    }
}

private fun printLetter(activity: Activity, web: WebView?) {
    val name = "BijliCheck"
    val adapter = web?.createPrintDocumentAdapter(name) ?: return
    (activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager)?.print(name, adapter, null)
}

@Composable
internal fun LetterStatus(letter: SavedLetter, onOpen: () -> Unit, onBack: () -> Unit, onChange: (SavedLetter) -> Unit) {
    val activity = LocalActivity.current
    val today = Instant.now().indiaDate()
    val tracking = letter.tracking
    val submitted = tracking.submitted
    val reminder = tracking.reminder
    var reference by rememberSaveable { mutableStateOf("") }
    Page({
        Row(Modifier.fillMaxWidth().padding(20.dp, 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            TextButton(stringResource(R.string.back), onBack)
            BlockButton(stringResource(R.string.see_letter), onOpen)
        }
    }) {
        BasicText(letter.subject, style = Look.Title)
        BasicText(
            stringResource(
                when {
                    tracking.closed -> R.string.status_solved
                    submitted != null -> R.string.status_sent
                    else -> R.string.status_unsent
                }
            ),
            Modifier.padding(top = 4.dp), Look.Body
        )
        TextButton(stringResource(R.string.share_text), {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, letter.subject).putExtra(Intent.EXTRA_TEXT, letter.text)
            activity?.startActivity(Intent.createChooser(send, null))
        })
        Rule()
        if (submitted == null) {
            Entry(
                stringResource(R.string.reference), reference, { reference = it }, KeyboardType.Text,
                blank = stringResource(R.string.reference_blank)
            )
            Hint(stringResource(R.string.reference_note))
            if (reference.isNotBlank()) TextButton(stringResource(R.string.mark_sent), {
                onChange(letter.copy(tracking = tracking.recordSubmission(reference, today)))
            })
            return@Page
        }
        Fact(stringResource(R.string.reference), tracking.reference.orEmpty())
        Fact(stringResource(R.string.sent_on), showDate(submitted))
        if (!tracking.closed) {
            if (reminder != null) Fact(stringResource(R.string.follow_up_on), showDate(reminder))
            Choice(
                R.string.follow_up, listOf(7L, 15L, 30L).map { submitted.plusDays(it) to stringResource(R.string.days_after, it.toInt()) },
                reminder, false
            ) { onChange(letter.copy(tracking = tracking.followUp(it))) }
            if (reminder != null) TextButton(stringResource(R.string.to_calendar), { activity?.let { addToCalendar(it, letter, reminder) } })
            TextButton(stringResource(R.string.mark_solved), { onChange(letter.copy(tracking = tracking.resolve())) })
        }
        Heading(R.string.ladder_heading)
        BasicText(stringResource(R.string.ladder), Modifier.padding(top = 8.dp), Look.Body)
        Hint(stringResource(R.string.ladder_note))
    }
}

/** Opens the phone's calendar with the day filled in. The user saves it there, so no permission is needed. */
private fun addToCalendar(activity: Activity, letter: SavedLetter, date: LocalDate) {
    val start = date.atTime(10, 0).atZone(INDIA).toInstant().toEpochMilli()
    try {
        activity.startActivity(
            Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                .putExtra(CalendarContract.Events.TITLE, letter.subject)
                .putExtra(CalendarContract.Events.DESCRIPTION, letter.tracking.reference)
        )
    } catch (_: ActivityNotFoundException) {
        android.widget.Toast.makeText(activity, R.string.no_calendar, android.widget.Toast.LENGTH_LONG).show()
    }
}
