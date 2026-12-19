package bijlicheck.vision.camera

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
import bijlicheck.app.TextButton
import bijlicheck.vision.records.ownReadings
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
    fun say(@StringRes message: Int) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    fun home() {
        mode = Mode.INVESTIGATE
        investigating = false
        sample = false
    }
    BackHandler(mode != Mode.INVESTIGATE && reviewing == null) { home() }
    val shot = reviewing
    val capture = mode
    if (capture == null) {
        Records(store.records, { ModeTabs(null, true) { mode = it } }, ::say, onInvestigate = { mode = Mode.INVESTIGATE; investigating = true })
    } else if (capture == Mode.INVESTIGATE) {
        if (investigating) InvestigationEntry(store, sample, ::home, ::say)
        else Home({ sample = it; investigating = true }, { mode = it })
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
            BillReview(shot, { ownReadings(store.records.readings()) }, { keep(it, null) }, ::retake)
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
    onError: (Int) -> Unit
) {
    val gallery = rememberGallery(mode, store, onCaptured, onError)
    CameraPermission({ heading(!gallery.busy) }, { GalleryButton(mode, gallery) }) {
        LiveCamera(mode, hint, heading, gallery, store, { onCaptured(Shot(it.path, at = Instant.now())) }, onError)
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
    onError: (Int) -> Unit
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
            .setDurationLimitMillis(TimeUnit.SECONDS.toMillis(LED_SECONDS)).build()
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
        mode, hint, heading,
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
                        stringResource(R.string.recorded, recordedSeconds, LED_SECONDS),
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
private fun Home(start: (Boolean) -> Unit, tool: (Mode?) -> Unit) {
    Page(bottom = {}) {
        BasicText(stringResource(R.string.app_name), style = Look.Label)
        Box(Modifier.fillMaxWidth().padding(vertical = 14.dp).background(Look.Lcd).padding(18.dp)) {
            BasicText(stringResource(R.string.inv_title), style = Look.Title)
        }
        BasicText(stringResource(R.string.inv_note), Modifier.padding(bottom = 16.dp), Look.Body)
        BlockButton(stringResource(R.string.start_case), { start(false) }, Modifier.fillMaxWidth())
        TextButton(stringResource(R.string.try_sample), { start(true) }, Modifier.fillMaxWidth())
        Rule()
        LinkRow(stringResource(R.string.mode_photo), stringResource(R.string.home_photo)) { tool(Mode.PHOTO) }
        LinkRow(stringResource(R.string.mode_led), stringResource(R.string.home_led)) { tool(Mode.LED) }
        LinkRow(stringResource(R.string.mode_bill), stringResource(R.string.home_bill)) { tool(Mode.BILL) }
        LinkRow(stringResource(R.string.mode_records), stringResource(R.string.home_records)) { tool(null) }
        Hint(stringResource(R.string.home_private))
    }
}
