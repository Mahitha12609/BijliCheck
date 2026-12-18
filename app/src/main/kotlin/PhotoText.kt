package bijlicheck.vision.text

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val LONGEST_SIDE = 4500

/** Opens a photo the right way up. Very large photos are reduced to save memory. */
suspend fun openPhoto(photo: File): Bitmap = withContext(Dispatchers.IO) {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(photo.path, options)
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > LONGEST_SIDE) options.inSampleSize *= 2
    val bitmap = BitmapFactory.decodeFile(photo.path, options) ?: throw IOException("Not a readable photo")
    val turn = when (ExifInterface(photo.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> return@withContext bitmap
    }
    Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(turn) }, true)
}

/** Reads printed text with the model bundled in the app. */
suspend fun readText(photo: Bitmap): PageText =
    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).use { client ->
        val result = suspendCancellableCoroutine { next ->
            client.process(InputImage.fromBitmap(photo, 0))
                .addOnSuccessListener { next.resume(it) }
                .addOnFailureListener { next.resumeWithException(it) }
        }
        val words = result.textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull { word ->
            word.boundingBox?.let { Word(word.text, Box(it.left, it.top, it.right, it.bottom)) }
        }
        PageText(result.text, words)
    }
