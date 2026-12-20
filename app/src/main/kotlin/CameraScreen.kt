package bijlicheck.vision.camera

import android.app.Activity
import android.content.Context
import android.util.Range
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.TorchState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recording
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.camera.view.video.AudioConfig
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import bijlicheck.app.BlockButton
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.Rule
import bijlicheck.app.SETTINGS_NAME
import bijlicheck.app.TextButton
import bijlicheck.vision.records.ownReadings
import bijlicheck.vision.voice.AskScreen
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.time.Instant
import java.util.Properties
import java.util.concurrent.TimeUnit

private const val LED_SECONDS = 60L

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val store = remember {
        CaptureStore(File(context.cacheDir, "pending"), File(context.filesDir, "evidence"))
    }
    // Null stands for the records, which need no camera.
    var mode by rememberSaveable { mutableStateOf<Mode?>(Mode.INVESTIGATE) }
    var investigating by rememberSaveable { mutableStateOf(false) }
    var sample by rememberSaveable { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf<Shot?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    fun say(@StringRes message: Int) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    fun home() {
        mode = Mode.INVESTIGATE
        investigating = false
        sample = false
        open = null
    }
    BackHandler(mode != Mode.INVESTIGATE && reviewing == null) { home() }
    val shot = reviewing
    val capture = mode
    val openTab = open
    if (settings) {
        SettingsPage(store, ::say) { settings = false }
    } else if (capture == null && openTab == "prepaid") {
        PrepaidEntry(store, ::say, ::home)
    } else if (capture == null && openTab == "replacement") {
        ReplacementEntry(store, ::say, ::home)
    } else if (capture == null && openTab != null) {
        // Usage and savings open the records on their own tab; the key starts each on the right tab.
        val initial = if (openTab == "usage") Screen.USAGE else Screen.SAVINGS
        key(initial) {
            Records(store, { ModeTabs(null, true) { mode = it; open = null } }, ::say, initial = initial,
                onInvestigate = { investigating = true; open = null })
        }
    } else if (capture == null) {
        Records(store, { ModeTabs(null, true) { mode = it } }, ::say, onInvestigate = { mode = Mode.INVESTIGATE; investigating = true })
    } else if (capture == Mode.INVESTIGATE) {
        if (asking) AskScreen(store.records) { asking = false }
        else if (investigating) InvestigationEntry(store, sample, ::home, ::say)
        // The items under More open screens that live at mode == null, so mode must go null with the tab name.
        else Home({ sample = it; investigating = true }, { mode = it }, { settings = true }, { asking = true }, { mode = null; open = it })
    } else if (capture == Mode.LED) {
        TruthTest(store, { ModeTabs(capture, true) { mode = it } }, ::say)
    } else if (shot == null) {
        Viewfinder(
            capture, if (mode == Mode.BILL) R.string.hint_bill else R.string.hint_photo,
            { enabled -> ModeTabs(mode, enabled) { mode = it } }, store, { reviewing = it }, ::say
        )
    } else {
        val file = File(shot.path)
        fun keep(record: Properties, at: Instant?) {
            if (shot.gallery) record.setProperty("photo.from", "gallery")
            try {
                store.keep(file, record, at)
                say(R.string.saved)
                reviewing = null
            } catch (_: FileAlreadyExistsException) {
                say(R.string.already_saved)
            } catch (_: IOException) {
                say(R.string.error_capture)
            }
        }
        fun retake() {
            file.delete()
            reviewing = null
        }
        if (mode == Mode.BILL) {
            BillReview(shot, { ownReadings(store.records.readings()) }, store, { keep(it, null) }, ::retake, ::home,
                { mode = Mode.LED; reviewing = null }, ::say)
        } else {
            PhotoReview(shot, ::keep, ::retake)
        }
    }
}

/**
 * Films, photographs or takes one from the gallery. [heading] is told whether the camera is free, so nobody can leave
 * in the middle of a recording.
 */
@Composable
internal fun Viewfinder(
    mode: Mode,
    @StringRes hint: Int,
    heading: @Composable (Boolean) -> Unit,
    store: CaptureStore,
    onCaptured: (Shot) -> Unit,
    onError: (Int) -> Unit,
    maxSeconds: Long = LED_SECONDS
) {
    val gallery = rememberGallery(mode, store, onCaptured, onError)
    CameraPermission({ heading(!gallery.busy) }, { GalleryButton(mode, gallery) }) {
        LiveCamera(mode, hint, heading, gallery, store, { onCaptured(Shot(it.path, at = Instant.now())) }, onError, maxSeconds)
    }
}

@Composable
internal fun GalleryButton(mode: Mode, gallery: Gallery) = TextButton(
    stringResource(
        when {
            gallery.busy -> R.string.gallery_copying
            mode == Mode.LED -> R.string.gallery_video
            else -> R.string.gallery_photo
        }
    ),
    gallery.open
)

@Composable
private fun LiveCamera(
    mode: Mode,
    @StringRes hint: Int,
    heading: @Composable (Boolean) -> Unit,
    gallery: Gallery,
    store: CaptureStore,
    onCaptured: (File) -> Unit,
    onError: (Int) -> Unit,
    maxSeconds: Long
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val executor = ContextCompat.getMainExecutor(context)
    val camera = CameraSelector.DEFAULT_BACK_CAMERA

    var available by remember { mutableStateOf(true) }
    var hasTorch by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var takingPhoto by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var seconds by remember { mutableLongStateOf(0) }

    val controller = remember {
        LifecycleCameraController(context).apply {
            cameraSelector = camera
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            // Frame rate matters more than resolution for counting pulses, and more phones reach 60 fps in HD.
            videoCaptureQualitySelector =
                QualitySelector.fromOrderedList(listOf(Quality.HD, Quality.FHD, Quality.SD))
        }
    }
    val torch by controller.torchState.observeAsState(TorchState.OFF)

    LaunchedEffect(mode) {
        controller.setEnabledUseCases(
            if (mode == Mode.LED) CameraController.VIDEO_CAPTURE else CameraController.IMAGE_CAPTURE
        )
    }
    LaunchedEffect(owner) {
        try {
            val provider = ProcessCameraProvider.awaitInstance(context)
            val info = camera.filter(provider.availableCameraInfos).firstOrNull()
            available = info != null
            if (info == null) return@LaunchedEffect
            hasTorch = info.hasFlashUnit()
            ledFrameRate(info.supportedFrameRateRanges.map { it.lower..it.upper })
                ?.let { controller.videoCaptureTargetFrameRate = Range(it.first, it.last) }
            controller.bindToLifecycle(owner)
            ready = true
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The camera may be disabled or already in use. Leave the picker available.
            available = false
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            recording?.stop()
            controller.unbind()
        }
    }

    fun takePhoto() {
        val file = store.newFile(mode)
        takingPhoto = true
        controller.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(), executor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                    takingPhoto = false
                    onCaptured(file)
                }

                override fun onError(exception: ImageCaptureException) {
                    takingPhoto = false
                    file.delete()
                    onError(R.string.error_capture)
                }
            }
        )
    }

    fun record() {
        val file = store.newFile(Mode.LED)
        val options = FileOutputOptions.Builder(file)
            .setDurationLimitMillis(TimeUnit.SECONDS.toMillis(maxSeconds)).build()
        seconds = 0
        recording = controller.startRecording(options, AudioConfig.AUDIO_DISABLED, executor) { event ->
            seconds = TimeUnit.NANOSECONDS.toSeconds(event.recordingStats.recordedDurationNanos)
            if (event is VideoRecordEvent.Finalize) {
                recording = null
                if (isComplete(event.error)) {
                    onCaptured(file)
                } else {
                    file.delete()
                    onError(R.string.error_interrupted)
                }
            }
        }
    }

    if (!available) {
        WithoutCamera({ heading(!gallery.busy) }, R.string.no_camera, R.string.no_camera_note, { GalleryButton(mode, gallery) })
        return
    }
    ViewfinderFrame(
        mode, hint, heading, maxSeconds,
        busy = takingPhoto || !ready || gallery.busy,
        recordedSeconds = if (recording != null) seconds else null,
        torchOn = if (hasTorch) torch == TorchState.ON else null,
        onTorch = { controller.enableTorch(torch != TorchState.ON) },
        onCapture = {
            val active = recording
            if (active != null) active.stop() else if (mode == Mode.LED) record() else takePhoto()
        },
        gallery = { GalleryButton(mode, gallery) }
    ) {
        AndroidView(
            factory = {
                PreviewView(it).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    this.controller = controller
                }
            },
            modifier = Modifier.fillMaxSize(),
            update = {
                it.scaleType = if (mode == Mode.BILL) PreviewView.ScaleType.FIT_CENTER else PreviewView.ScaleType.FILL_CENTER
                it.keepScreenOn = recording != null
            }
        )
    }
}

/** [recordedSeconds] is null when not recording, [torchOn] when the phone has no light. */
@Composable
internal fun ViewfinderFrame(
    mode: Mode,
    @StringRes hint: Int,
    heading: @Composable (Boolean) -> Unit,
    maxSeconds: Long,
    busy: Boolean,
    recordedSeconds: Long?,
    torchOn: Boolean?,
    onTorch: () -> Unit,
    onCapture: () -> Unit,
    gallery: @Composable () -> Unit,
    preview: @Composable () -> Unit
) {
    val photo = mode != Mode.LED
    Column(Modifier.fillMaxSize().background(Look.Casing).safeDrawingPadding()) {
        Box(Modifier.padding(horizontal = 20.dp)) { heading(!busy && recordedSeconds == null) }
        Box(Modifier.weight(1f).fillMaxWidth().background(Look.Ink).clipToBounds(), Alignment.Center) {
            preview()
            Box((if (photo) Modifier.fillMaxSize().padding(26.dp) else Modifier.size(92.dp)).cornerMarks())
        }
        Column(Modifier.padding(20.dp, 14.dp, 20.dp, 12.dp), Arrangement.spacedBy(12.dp)) {
            BasicText(stringResource(hint), Modifier.heightIn(min = 46.dp), Look.Body)
            // Stays in place while recording, so the picture does not jump.
            Box(Modifier.heightIn(min = 48.dp), Alignment.CenterStart) { if (recordedSeconds == null) gallery() }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                if (recordedSeconds != null) {
                    BasicText(
                        stringResource(R.string.recorded, recordedSeconds, maxSeconds),
                        style = Look.Digits.copy(color = Look.Lamp, fontSize = 24.sp)
                    )
                } else if (torchOn != null) {
                    TextButton(stringResource(if (torchOn) R.string.torch_off else R.string.torch_on), onTorch)
                } else {
                    Spacer(Modifier)
                }
                BlockButton(
                    stringResource(
                        when {
                            recordedSeconds != null -> R.string.stop
                            photo -> R.string.take_photo
                            else -> R.string.record
                        }
                    ),
                    onCapture, enabled = !busy, color = if (recordedSeconds != null) Look.Lamp else Look.Ink
                )
            }
        }
    }
}

@Composable
internal fun ModeTabs(mode: Mode?, enabled: Boolean, onMode: (Mode?) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(22.dp)) {
        for ((each, name) in listOf(
            Mode.INVESTIGATE to R.string.inv_mode_tab,
            Mode.PHOTO to R.string.mode_photo, Mode.LED to R.string.mode_led, Mode.BILL to R.string.mode_bill,
            null to R.string.mode_records
        )) Tab(stringResource(name), mode == each, enabled) { onMode(each) }
    }
}

@Composable
private fun Tab(text: String, chosen: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 52.dp)
            .clickable(enabled, role = Role.Tab, onClick = onClick)
            .semantics { selected = chosen }
            .drawBehind {
                if (chosen) drawRect(Look.Ink, Offset(0f, size.height - 4.dp.toPx()), Size(size.width, 4.dp.toPx()))
            },
        Alignment.Center
    ) { BasicText(text, style = Look.Label.copy(color = if (chosen) Look.Ink else Look.Faded)) }
}

/** Four corner marks, so the frame does not cover what is being photographed. */
private fun Modifier.cornerMarks() = drawBehind {
    val arm = minOf(size.minDimension / 4, 30.dp.toPx())
    for (x in listOf(0f, size.width)) for (y in listOf(0f, size.height)) {
        val corner = Offset(x, y)
        val inX = if (x == 0f) arm else -arm
        val inY = if (y == 0f) arm else -arm
        // The dark edge keeps the marks visible on a pale meter.
        for ((color, width) in listOf(Look.Ink to 7.dp, Look.Lcd to 3.dp)) {
            drawLine(color, corner, corner + Offset(inX, 0f), width.toPx(), StrokeCap.Square)
            drawLine(color, corner, corner + Offset(0f, inY), width.toPx(), StrokeCap.Square)
        }
    }
}


@Composable
private fun Home(
    start: (Boolean) -> Unit, tool: (Mode?) -> Unit, openSettings: () -> Unit, onAsk: () -> Unit, open: (String) -> Unit
) {
    var more by rememberSaveable { mutableStateOf(false) }
    Page(bottom = {}) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            BasicText(stringResource(R.string.app_name), style = Look.Title)
            Box(
                Modifier.size(48.dp).clickable(role = Role.Button, onClick = openSettings),
                Alignment.Center
            ) { BasicText("⚙", style = Look.Label) }
        }
        BasicText(stringResource(R.string.home_subtitle), Modifier.padding(bottom = 14.dp), Look.Body)
        Card(stringResource(R.string.home_bill_card), stringResource(R.string.home_bill)) { tool(Mode.BILL) }
        Card(stringResource(R.string.home_meter_card), stringResource(R.string.home_led)) { tool(Mode.LED) }
        Card(stringResource(R.string.home_why_card), stringResource(R.string.inv_note)) { start(false) }
        Rule()
        // The three questions are the big cards. Everything else is behind a small More.
        SmallRow(stringResource(R.string.more_title)) { more = !more }
        if (more) {
            SmallRow(stringResource(R.string.voice_ask_title)) { onAsk }
            SmallRow(stringResource(R.string.home_save_reading)) { tool(Mode.PHOTO) }
            SmallRow(stringResource(R.string.home_my_records)) { tool(null) }
            SmallRow(stringResource(R.string.more_usage)) { open("usage") }
            SmallRow(stringResource(R.string.more_appliances)) { open("savings") }
            SmallRow(stringResource(R.string.more_savings)) { open("savings") }
            SmallRow(stringResource(R.string.more_prepaid)) { open("prepaid") }
            SmallRow(stringResource(R.string.more_replacement)) { open("replacement") }
            SmallRow(stringResource(R.string.try_sample)) { start(true) }
            SmallRow(stringResource(R.string.more_settings)) { openSettings() }
        }
        Hint(stringResource(R.string.home_private))
    }
}

/** One of the three big cards on the home page. */
@Composable
private fun Card(title: String, note: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).background(Look.Lcd)
            .clickable(role = Role.Button, onClick = onClick).padding(18.dp)
    ) {
        Column {
            BasicText(title, style = Look.Label)
            BasicText(note, Modifier.padding(top = 4.dp), Look.Note)
        }
    }
}

/** One of the smaller links below the cards. */
@Composable
private fun SmallRow(text: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 12.dp)) {
        BasicText(text, style = Look.Label)
    }
    Rule()
}

/** Language choice and a full data wipe; the chosen language applies when the activity restarts. */
@Composable
private fun SettingsPage(store: CaptureStore, say: (Int) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences(SETTINGS_NAME, Context.MODE_PRIVATE) }
    val current = remember { preferences.getString("language", null) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    Page(bottom = {
        TextButton(stringResource(R.string.back), onClose, Modifier.padding(horizontal = 20.dp))
    }) {
        BasicText(stringResource(R.string.settings_title), style = Look.Title)
        BasicText(stringResource(R.string.home_private), Modifier.padding(top = 4.dp, bottom = 8.dp), Look.Note)
        Rule()
        Choice(
            R.string.settings_language,
            listOf(
                null to stringResource(R.string.language_system),
                "en" to stringResource(R.string.language_english),
                "hi" to stringResource(R.string.language_hindi)
            ),
            current, false
        ) { chosen ->
            if (chosen != current) {
                preferences.edit().putString("language", chosen).apply()
                (context as? Activity)?.recreate()
                onClose()
            }
        }
        Hint(stringResource(R.string.language_note))
        Rule()
        TextButton(
            stringResource(if (confirming) R.string.settings_wipe_confirm else R.string.settings_wipe),
            {
                if (confirming) {
                    store.wipe()
                    say(R.string.wiped)
                    confirming = false
                } else {
                    confirming = true
                }
            }, Modifier.fillMaxWidth()
        )
        BasicText(stringResource(R.string.settings_wipe_note), Modifier.padding(top = 8.dp), Look.Note)
    }
}
