package bijlicheck.vision.meter

import android.graphics.Bitmap
import bijlicheck.vision.text.Box
import bijlicheck.vision.text.Word
import bijlicheck.vision.text.openPhoto
import bijlicheck.vision.text.readText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val DISPLAY_SEARCH_SIDE = 1200

/** Reads the label and the kWh display. Throws if the photo cannot be read. */
suspend fun recogniseMeter(photo: File): MeterLabel {
    val picture = openPhoto(photo)
    val page = readText(picture)
    val read = readMeterLabel(page.text)
    val label = if (read.subject == Subject.BILL || read.details.serial != null) read
    else read.copy(details = read.details.copy(serial = serialAboveCaption(page.rows)))
    if (label.subject == Subject.BILL || page.rows.none { kwhSign(it) != null }) return label
    val kwh = withContext(Dispatchers.Default) { displayReading(page.rows, findSegments(picture)) }
    return label.copy(details = label.details.copy(kwh = kwh))
}

private fun findSegments(picture: Bitmap): List<SegmentNumber> {
    val scale = minOf(1.0, DISPLAY_SEARCH_SIDE.toDouble() / maxOf(picture.width, picture.height))
    val small = Bitmap.createScaledBitmap(
        picture, (picture.width * scale).toInt(), (picture.height * scale).toInt(), true
    )
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    for (i in pixels.indices) {
        val colour = pixels[i]
        pixels[i] = ((colour shr 16 and 255) * 3 + (colour shr 8 and 255) * 6 + (colour and 255)) / 10
    }
    fun full(value: Int) = (value / scale).toInt()
    return readSegments(Grey(small.width, small.height, pixels)).map {
        it.copy(box = Box(full(it.box.left), full(it.box.top), full(it.box.right), full(it.box.bottom)))
    }
}
