package bijlicheck.vision.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import bijlicheck.app.Look
import bijlicheck.app.R
import bijlicheck.app.TextButton
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import java.io.File

/** Zoom affects only this viewer. The OCR reader and the stored evidence use the original file. */
@Composable
internal fun FullBill(file: File, close: () -> Unit) {
    val context = LocalContext.current
    val request = remember(file) {
        ImageRequest.Builder(context).data(file).size(4096, 4096).scale(Scale.FIT).build()
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    var picture by remember { mutableStateOf(Size.Zero) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Look.Casing).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), Arrangement.SpaceBetween) {
                TextButton(stringResource(R.string.back), close)
                TextButton(stringResource(R.string.bill_fit), { shift = Offset.Zero; scale = 1f })
            }
            BasicText(stringResource(R.string.bill_gestures), Modifier.padding(12.dp), Look.Note)
            Box(Modifier.weight(1f).fillMaxWidth().background(Look.Ink).clipToBounds()
                .pointerInput(picture) {
                    if (picture.isEmpty()) return@pointerInput
                    val fit = minOf(size.width / picture.width, size.height / picture.height)
                    val maxZoom = maxOf(8f, 2f * size.width / (picture.width * fit))
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, maxZoom)
                        val focus = centroid - Offset(size.width / 2f, size.height / 2f)
                        val moved = focus + (shift - focus) * (next / scale) + pan
                        val dx = maxOf(0f, (picture.width * fit * next - size.width) / 2)
                        val dy = maxOf(0f, (picture.height * fit * next - size.height) / 2)
                        shift = Offset(moved.x.coerceIn(-dx, dx), moved.y.coerceIn(-dy, dy))
                        scale = next
                    }
                }) {
                AsyncImage(request, stringResource(R.string.bill_photo),
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = shift.x
                        translationY = shift.y
                    }, contentScale = ContentScale.Fit,
                    onSuccess = { picture = it.painter.intrinsicSize })
            }
        }
    }
}
