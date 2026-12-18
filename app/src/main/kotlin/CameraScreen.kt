package bijlicheck.vision.camera

import android.util.Range
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import bijlicheck.app.R
import coil.compose.AsyncImage
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val LED_SECONDS = 60L

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val store = remember {
        CaptureStore(File(context.cacheDir, "pending"), File(context.filesDir, "evidence"))
    }
    var mode by rememberSaveable { mutableStateOf(Mode.PHOTO) }
    var reviewing by rememberSaveable { mutableStateOf<String?>(null) }
    fun say(@StringRes message: Int) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    val path = reviewing
    if (path == null) {
        Viewfinder(mode, { mode = it }, store, { reviewing = it.path }, ::say)
    } else {
        val file = File(path)
        Review(
            file, mode,
            onKeep = {
                try {
                    store.keep(file)
                    say(R.string.saved)
                    reviewing = null
                } catch (_: IOException) {
                    say(R.string.error_capture)
                }
            },
            onRetake = {
                file.delete()
                reviewing = null
            }
        )
    }
}

@Composable
private fun Viewfinder(
    mode: Mode,
    onMode: (Mode) -> Unit,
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
            if (mode == Mode.PHOTO) CameraController.IMAGE_CAPTURE else CameraController.VIDEO_CAPTURE
        )
    }
    LaunchedEffect(owner) {
        val provider = ProcessCameraProvider.awaitInstance(context)
        val info = camera.filter(provider.availableCameraInfos).firstOrNull()
        available = info != null
        if (info == null) return@LaunchedEffect
        hasTorch = info.hasFlashUnit()
        ledFrameRate(info.supportedFrameRateRanges.map { it.lower..it.upper })
            ?.let { controller.videoCaptureTargetFrameRate = Range(it.first, it.last) }
        controller.bindToLifecycle(owner)
        ready = true
    }
    DisposableEffect(Unit) {
        onDispose {
            recording?.stop()
            controller.unbind()
        }
    }

    fun takePhoto() {
        val file = store.newFile(Mode.PHOTO)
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
        Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) { Text(stringResource(R.string.no_camera)) }
        return
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = {
                PreviewView(it).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    this.controller = controller
                }
            },
            modifier = Modifier.fillMaxSize(),
            update = { it.keepScreenOn = recording != null }
        )
        val guide = if (mode == Mode.PHOTO) Modifier.fillMaxWidth(0.85f).height(140.dp) else Modifier.size(96.dp)
        Box(Modifier.align(Alignment.Center).then(guide).border(3.dp, Color.Yellow, RoundedCornerShape(12.dp)))

        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Mode.entries.forEachIndexed { index, item ->
                        SegmentedButton(
                            selected = mode == item,
                            onClick = { onMode(item) },
                            shape = SegmentedButtonDefaults.itemShape(index, Mode.entries.size),
                            enabled = recording == null && !takingPhoto
                        ) {
                            Text(stringResource(if (item == Mode.PHOTO) R.string.mode_photo else R.string.mode_led))
                        }
                    }
                }
                Text(
                    stringResource(if (mode == Mode.PHOTO) R.string.hint_photo else R.string.hint_led),
                    color = Color.White
                )
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                if (hasTorch) {
                    FilledTonalButton(onClick = { controller.enableTorch(torch != TorchState.ON) }) {
                        Text(stringResource(if (torch == TorchState.ON) R.string.torch_off else R.string.torch_on))
                    }
                }
                val active = recording
                when {
                    active != null -> Button(onClick = active::stop) { Text(stringResource(R.string.stop, seconds)) }
                    mode == Mode.LED -> Button(onClick = ::record, enabled = ready) { Text(stringResource(R.string.record)) }
                    else -> Button(onClick = ::takePhoto, enabled = ready && !takingPhoto) {
                        Text(stringResource(R.string.take_photo))
                    }
                }
            }
        }
    }
}

@Composable
private fun Review(file: File, mode: Mode, onKeep: () -> Unit, onRetake: () -> Unit) {
    BackHandler(onBack = onRetake)
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(16.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            if (mode == Mode.PHOTO) {
                AsyncImage(file, stringResource(R.string.photo_review), Modifier.fillMaxSize())
            } else {
                AndroidView(factory = {
                    VideoView(it).apply {
                        setOnPreparedListener { player ->
                            player.isLooping = true
                            start()
                        }
                        setVideoPath(file.path)
                    }
                })
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
            OutlinedButton(onClick = onRetake) { Text(stringResource(R.string.retake)) }
            Button(onClick = onKeep) { Text(stringResource(R.string.keep)) }
        }
    }
}
