package bijlicheck.vision.text

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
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

/** Print smaller than this, in pixels, reads much better at twice the size. Larger print reads worse. */
private const val SMALL_PRINT = 30

/**
 * Reads printed text with the model bundled in the app. Photos sent through messaging apps are shrunk, so if most of
 * the print is small the photo is enlarged and read again.
 */
suspend fun readText(photo: Bitmap): PageText =
    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).use { client ->
        val page = client.read(photo, 1)
        val heights = page.words.map { it.box.height }.sorted()
        val small = heights.isNotEmpty() && heights[heights.size / 2] < SMALL_PRINT
        if (!small || maxOf(photo.width, photo.height) * 2 > LONGEST_SIDE) return@use page
        val large = withContext(Dispatchers.Default) { Bitmap.createScaledBitmap(photo, photo.width * 2, photo.height * 2, true) }
        client.read(large, 2)
    }

/** The words are placed as in the photo before it was enlarged by [times]. */
private suspend fun TextRecognizer.read(picture: Bitmap, times: Int): PageText {
    val result = suspendCancellableCoroutine { next ->
        process(InputImage.fromBitmap(picture, 0))
            .addOnSuccessListener { next.resume(it) }
            .addOnFailureListener { next.resumeWithException(it) }
    }
    val words = result.textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull { word ->
        word.boundingBox?.let { Word(word.text, Box(it.left / times, it.top / times, it.right / times, it.bottom / times)) }
    }
    return PageText(result.text, words)
}
