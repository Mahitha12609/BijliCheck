package bijlicheck.vision.meter

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Reads a meter photo with the text model bundled in the app. Throws if the photo cannot be read. */
suspend fun recogniseMeter(context: Context, photo: File): MeterLabel {
    val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, Uri.fromFile(photo)) }
    return TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).use { client ->
        val text = suspendCancellableCoroutine { next ->
            client.process(image)
                .addOnSuccessListener { next.resume(it.text) }
                .addOnFailureListener { next.resumeWithException(it) }
        }
        readMeterLabel(text)
    }
}
