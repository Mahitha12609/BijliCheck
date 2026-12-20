package bijlicheck.vision.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import bijlicheck.app.BlockButton
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.Rule
import bijlicheck.app.TextButton
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.records.SavedBill
import bijlicheck.vision.records.SavedRecords
import bijlicheck.vision.records.SavedTest
import bijlicheck.vision.records.indiaDate
import bijlicheck.vision.camera.Page
import bijlicheck.vision.camera.Problem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import java.util.Locale

// ── Pure question → answer logic (unit-testable, no Android) ──

enum class Ask { HIGH_BILL, UNITS, DUE, METER, NONE }

/** The recognized question [kind] with the raw values the answer needs. Empty [parts] means "understood, no data yet". */
data class VoiceAnswer(val kind: Ask, val parts: Map<String, String>)

object VoiceAnswers {

    private fun has(text: String, words: List<String>) = words.any { text.contains(it) }

    fun answer(question: String, bills: List<SavedBill>, tests: List<SavedTest>): VoiceAnswer {
        val q = question.lowercase(Locale.ROOT)
        val latest = bills.maxByOrNull { it.id }
        val test = tests.maxByOrNull { it.id }
        if (has(q, listOf("due", "बकाया", "देय", "तारीख", "last date"))) return due(latest)
        if (has(q, listOf("unit", "kwh", "यूनिट", "इकाई", "reading"))) return units(latest)
        if (has(q, listOf("meter", "मीटर"))) return meter(test)
        if (has(q, listOf("high", "महंगा", "महँगा", "expensive", "ज़्यादा", "ज्यादा")) ||
            (has(q, listOf("why", "क्यों")) && has(q, listOf("bill", "बिल")))
        ) return high(latest)
        return VoiceAnswer(Ask.NONE, emptyMap())
    }

    private fun due(bill: SavedBill?) = VoiceAnswer(Ask.DUE, mapOf("day" to valueOrBlank(bill, BillField.DUE)))

    private fun units(bill: SavedBill?) = VoiceAnswer(Ask.UNITS, mapOf("units" to valueOrBlank(bill, BillField.UNITS)))

    private fun high(bill: SavedBill?): VoiceAnswer {
        if (bill == null) return VoiceAnswer(Ask.HIGH_BILL, emptyMap())
        return VoiceAnswer(
            Ask.HIGH_BILL, mapOf(
                "payable" to valueOrBlank(bill, BillField.PAYABLE),
                "units" to valueOrBlank(bill, BillField.UNITS),
                "arrears" to valueOrBlank(bill, BillField.ARREARS)
            )
        )
    }

    private fun meter(test: SavedTest?): VoiceAnswer {
        if (test == null) return VoiceAnswer(Ask.METER, emptyMap())
        val parts = mutableMapOf(
            "day" to test.at.indiaDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
        )
        test.verdict?.let { parts["verdict"] = it.name }
        test.off?.let { parts["off"] = it.name }
        return VoiceAnswer(Ask.METER, parts)
    }

    private fun valueOrBlank(bill: SavedBill?, field: BillField) = bill?.entry?.text?.get(field).orEmpty()
}

// ── Speaking (Android TextToSpeech) ──

class Speaker(private val context: Context) {
    val ready = mutableStateOf<Boolean?>(null)
    private var tts: TextToSpeech? = null
    private var pending: String? = null

    fun ensure(lang: String) {
        if (ready.value != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            ready.value = status == TextToSpeech.SUCCESS
            tts?.language = Locale.forLanguageTag(lang)
            pending?.let { speakNow(it) }
            pending = null
        }
    }

    fun speak(text: String, lang: String) {
        val t = tts
        if (t == null || ready.value != true) {
            pending = text
            return
        }
        t.language = Locale.forLanguageTag(lang)
        speakNow(text)
    }

    private fun speakNow(text: String) = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "bijlicheck-voice")

    fun close() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}

/** A "Listen" row that reads [text] aloud; shows a quiet note when the phone cannot speak. */
@Composable
internal fun SpeakButton(text: String) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val lang = remember { configuration.locales[0].language }
    val speaker = remember { Speaker(context) }
    var missing by remember { mutableStateOf(false) }
    DisposableEffect(speaker) { onDispose { speaker.close() } }
    Column {
        TextButton(stringResource(R.string.listen), {
            if (missing) return@TextButton
            if (speaker.ready.value == false) missing = true
            else {
                speaker.ensure(lang)
                speaker.speak(text, lang)
            }
        })
        if (missing) Problem(R.string.voice_no_tts)
    }
}

// ── Ask by voice (Android SpeechRecognizer) ──

private class Hearing(context: Context, private val langTag: String, onResult: (String) -> Unit, onError: () -> Unit) {
    private val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)

    init {
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { onResult(it) } ?: onError()
            }

            override fun onError(error: Int) = onError()
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    fun start() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
        recognizer.startListening(intent)
    }

    fun stop() = recognizer.stopListening()

    fun destroy() = recognizer.destroy()
}

@Composable
internal fun AskScreen(records: SavedRecords, onClose: () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val lang = remember { configuration.locales[0].language }
    val langTag = remember(lang) { if (lang == "hi") "hi-IN" else "en-IN" }
    val speaker = remember { Speaker(context) }
    var data by remember { mutableStateOf<Pair<List<SavedBill>, List<SavedTest>>?>(null) }
    var phase by rememberSaveable { mutableStateOf(0) } // 0 idle, 1 listening, 2 answered
    var heardLine by rememberSaveable { mutableStateOf("") }
    var answer by remember { mutableStateOf<VoiceAnswer?>(null) }
    var erred by remember { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    var deniedMic by rememberSaveable { mutableStateOf(false) }

    // One answer path for both the microphone and the typed box.
    fun ask(text: String) {
        val trimmed = text.trim()
        phase = 2
        if (trimmed.isBlank()) {
            heardLine = ""
            erred = true
            answer = null
            return
        }
        heardLine = trimmed
        erred = false
        val (bills, tests) = data ?: (emptyList<SavedBill>() to emptyList<SavedTest>())
        answer = VoiceAnswers.answer(trimmed, bills, tests)
    }

    val hearing = remember(langTag) { Hearing(context, langTag, { ask(it) }, { ask("") }) }
    DisposableEffect(hearing, speaker) {
        onDispose {
            hearing.destroy()
            speaker.close()
        }
    }
    LaunchedEffect(Unit) { data = withContext(Dispatchers.IO) { records.bills() to records.tests() } }
    val answerLine = when {
        erred -> stringResource(R.string.voice_hearing_wrong)
        answer != null -> {
            val a = answer!!
            val r = render(a)
            LaunchedEffect(a, r) { if (r.isNotBlank()) { speaker.ensure(langTag); speaker.speak(r, langTag) } }
            r
        }
        else -> null
    }

    fun micAllowed() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(micAllowed()) }
    // Granting from the dialog starts listening straight away; refusing says so instead of staying silent.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        deniedMic = !ok
        if (ok) {
            phase = 1
            answer = null
            erred = false
            hearing.start()
        }
    }
    // Picks up a change made in the settings app while this screen was open.
    LifecycleResumeEffect(Unit) {
        granted = micAllowed()
        onPauseOrDispose { }
    }
    val canHear = remember { hasHearing(context) }

    fun startListening() {
        if (!granted) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            deniedMic = false
            phase = 1
            answer = null
            erred = false
            hearing.start()
        }
    }

    val typedLabel = stringResource(R.string.voice_type_label)
    Page(bottom = { BlockButton(stringResource(R.string.back), onClose) }) {
        BasicText(stringResource(R.string.voice_ask_title), style = Look.Title)
        BasicText(stringResource(R.string.voice_ask_note), Modifier.padding(top = 4.dp, bottom = 16.dp), Look.Body)
        if (!canHear) {
            Problem(R.string.voice_unavailable)
        } else if (phase == 1) {
            BasicText(stringResource(R.string.voice_listening), Modifier.padding(vertical = 10.dp), Look.Label)
            BlockButton(stringResource(R.string.voice_stop), {
                hearing.stop()
                phase = 0
            })
        } else {
            BlockButton(stringResource(R.string.voice_tap), ::startListening)
            if (deniedMic) Problem(R.string.voice_permission_denied)
        }
        if (heardLine.isNotBlank()) {
            BasicText(stringResource(R.string.voice_heard, heardLine), Modifier.padding(top = 14.dp), Look.Label)
        }
        if (answerLine != null) {
            Rule(Modifier.padding(vertical = 10.dp))
            BasicText(answerLine, Modifier.padding(top = 8.dp), Look.Body)
        }
        // Typing always works, with or without a microphone or recognition.
        Rule(Modifier.padding(vertical = 14.dp))
        BasicText(typedLabel, Modifier.padding(bottom = 6.dp), Look.Label)
        BasicTextField(
            typed, { typed = it },
            Modifier.fillMaxWidth().background(Look.Lcd).padding(horizontal = 12.dp)
                .semantics { contentDescription = typedLabel },
            textStyle = Look.Body,
            singleLine = true,
            cursorBrush = SolidColor(Look.Ink),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                    if (typed.isEmpty()) BasicText(stringResource(R.string.voice_type_hint), style = Look.Note.copy(color = Look.Faded))
                    field()
                }
            }
        )
        BlockButton(
            stringResource(R.string.voice_ask_button), { ask(typed); typed = "" },
            Modifier.padding(top = 10.dp), enabled = typed.isNotBlank()
        )
    }
}

private fun hasHearing(context: Context): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

@Composable
private fun render(answer: VoiceAnswer): String {
    val values = answer.parts
    val empty = answer.kind != Ask.NONE && values.isEmpty()
    return when {
        answer.kind == Ask.NONE -> stringResource(R.string.voice_no_match)
        empty -> stringResource(R.string.voice_no_data)
        answer.kind == Ask.UNITS -> stringResource(R.string.voice_answer_units, values["units"].orEmpty())
        answer.kind == Ask.DUE -> stringResource(R.string.voice_answer_due, values["day"].orEmpty())
        answer.kind == Ask.HIGH_BILL -> stringResource(
            R.string.voice_answer_high, values["payable"].orEmpty(), values["units"].orEmpty(), values["arrears"].orEmpty()
        )
        else -> {
            val verdict = when (values["verdict"]) {
                "NORMAL" -> stringResource(R.string.q2_accurate_title)
                "SLIGHTLY_HIGH", "SLIGHTLY_LOW" -> stringResource(R.string.q2_retest_title)
                "HIGH" -> stringResource(R.string.q2_fast_title)
                "LOW" -> stringResource(R.string.low_title)
                else -> ""
            }
            val off = when (values["off"]) {
                "QUIET" -> stringResource(R.string.creep_quiet_title)
                "BLINKING" -> stringResource(R.string.creep1_blinking_title)
                else -> ""
            }
            buildString {
                if (verdict.isNotBlank()) append(stringResource(R.string.voice_answer_meter, values["day"].orEmpty(), verdict))
                if (off.isNotBlank()) {
                    if (isNotEmpty()) append(" ")
                    append(stringResource(R.string.voice_answer_off, off))
                }
            }
        }
    }
}
