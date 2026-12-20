package bijlicheck.vision.text

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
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
private suspend fun TextRecognizer.read(picture: Bitmap, times: Int, bill: Boolean = false): PageText {
    val result = suspendCancellableCoroutine { next ->
        process(InputImage.fromBitmap(picture, 0))
            .addOnSuccessListener { next.resume(it) }
            .addOnFailureListener { next.resumeWithException(it) }
    }
    val lines = result.textBlocks.flatMap { it.lines }
    // Receipts can bend. Estimate the local baseline from nearby long text lines, including labels
    // whose amounts ML Kit placed in a separate column. Do not rotate or clip the source pixels.
    val slopes = if (!bill) emptyList() else lines.mapNotNull { line ->
        val corners = line.cornerPoints ?: return@mapNotNull null
        val bounds = line.boundingBox ?: return@mapNotNull null
        if (corners.size < 2) return@mapNotNull null
        val dx = corners[1].x - corners[0].x
        if (dx < 4 * bounds.height() || dx == 0) return@mapNotNull null
        val slope = (corners[1].y - corners[0].y).toDouble() / dx
        if (kotlin.math.abs(slope) > 0.2) null else bounds.centerY() to slope
    }
    val words = lines.flatMap { line ->
        val y = line.boundingBox?.centerY() ?: 0
        val nearby = slopes.sortedBy { kotlin.math.abs(it.first - y) }.take(5).map { it.second }.sorted()
        val slope = nearby.getOrNull(nearby.size / 2) ?: 0.0
        line.elements.mapNotNull { word ->
            word.boundingBox?.let {
                val offset = ((it.centerX() - picture.width / 2) * slope).toInt()
                Word(word.text, Box(it.left / times, (it.top - offset) / times, it.right / times, (it.bottom - offset) / times))
            }
        }
    }
    return PageText(result.text, words)
}

/** Bills are decoded separately from meter photos. Exif can place a tall receipt sideways in the JPEG. */
@Suppress("DEPRECATION")
suspend fun readBillText(file: File): PageText = withContext(Dispatchers.IO) {
    val decoder = try {
        BitmapRegionDecoder.newInstance(file.path, false)
    } catch (_: IOException) { null }
      catch (_: IllegalArgumentException) { null }
        ?: return@withContext readText(openPhoto(file))
    try {
        val orientation = try {
            ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
        } catch (_: IOException) { 1 }
        val swap = orientation in 5..8
        val width = if (swap) decoder.height else decoder.width
        val height = if (swap) decoder.width else decoder.height
        if (width > 1100 && maxOf(width, height) <= LONGEST_SIDE && height < width * 2) {
            return@withContext readText(openPhoto(file))
        }
        val bands = BillBands(width, height)
        val matrix = Matrix().apply {
            when (orientation) {
                2 -> setScale(-1f, 1f)
                3 -> setRotate(180f)
                4 -> setScale(1f, -1f)
                5 -> { setRotate(90f); postScale(-1f, 1f) }
                6 -> setRotate(90f)
                7 -> { setRotate(90f); postScale(1f, -1f) }
                8 -> setRotate(-90f)
            }
        }
        val options = BitmapFactory.Options().apply { inSampleSize = bands.sample }
        val words = mutableListOf<Word>()
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).use { client ->
            for (band in bands.strips) {
                ensureActive()
                val reversed = orientation in setOf(3, 4, 7, 8)
                val from = if (reversed) height - band.bottom else band.top
                val to = if (reversed) height - band.top else band.bottom
                val region = if (swap) Rect(from, 0, to, width) else Rect(0, from, width, to)
                val raw = decoder.decodeRegion(region, options) ?: throw IOException("Unreadable bill strip")
                val upright = if (matrix.isIdentity) raw else
                    Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
                if (upright !== raw) raw.recycle()
                val factor = bands.enlargement
                val image = if (factor == 1) upright else Bitmap.createScaledBitmap(
                    upright, upright.width * factor, upright.height * factor, true)
                if (image !== upright) upright.recycle()
                val result = client.read(image, 1, bill = true)
                image.recycle()
                words += result.words.mapNotNull { band.place(it, bands.sample, factor) }
            }
        }
        PageText(words.joinToString(" ") { it.text }, words)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Some gallery formats have a full-image decoder only.
        readText(openPhoto(file))
    } finally {
        decoder.recycle()
    }
}
